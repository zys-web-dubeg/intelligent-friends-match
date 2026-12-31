package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.PairRelation;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.util.PartnerConversationIdentity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class AiActionConfirmationService {
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private final PartnerMatchingService partnerMatchingService;
    private final UserProfileService userProfileService;
    private final TeamService teamService;
    private final Clock clock;
    private final Map<String, PendingAction> pendingActions = new LinkedHashMap<>();

    @Autowired
    public AiActionConfirmationService(PartnerMatchingService partnerMatchingService,
                                       UserProfileService userProfileService, TeamService teamService) {
        this(partnerMatchingService, userProfileService, teamService, Clock.systemUTC());
    }

    AiActionConfirmationService(PartnerMatchingService partnerMatchingService,
                                UserProfileService userProfileService, TeamService teamService, Clock clock) {
        this.partnerMatchingService = partnerMatchingService;
        this.userProfileService = userProfileService;
        this.teamService = teamService;
        this.clock = clock;
    }

    public Proposal proposeInvitation(String memoryId, Long targetUserId, String message) {
        Long userId = PartnerConversationIdentity.userId(memoryId);
        requirePositiveId(targetUserId);
        if (userId.equals(targetUserId) || (message != null && message.length() > 500)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "邀请对象或留言无效，留言最多500个字符");
        }
        String invitation = message == null ? "" : message.trim();
        return propose(memoryId, Kind.INVITE, targetUserId, invitation, "发送伙伴邀请",
                "向用户 #" + targetUserId + " 发送伙伴邀请。留言：" + (invitation.isEmpty() ? "无" : invitation), null);
    }

    public Proposal proposeRequestDecision(String memoryId, Long requestId, boolean accept) {
        requirePositiveId(requestId);
        Long userId = PartnerConversationIdentity.userId(memoryId);
        PairRelation request = partnerMatchingService.getPendingRequestForConfirmation(requestId, userId);
        if (request.getRequestVersion() == null || request.getRequestVersion() <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请求已变化，请刷新后重新准备操作");
        }
        String decision = accept ? "接受" : "拒绝";
        return propose(memoryId, accept ? Kind.ACCEPT : Kind.REJECT, requestId, null,
                decision + "匹配请求", decision + "来自用户 #" + request.getFromUserId() + " 的请求 #" + requestId
                        + "。留言：" + (request.getMessage() == null ? "无" : request.getMessage())
                        + "。确认后将通知对方。", request.getRequestVersion());
    }

    public Proposal proposeTagsUpdate(String memoryId, String tags) {
        if (tags == null || tags.isBlank() || tags.length() > 1000) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请输入1到1000个字符的标签");
        }
        return propose(memoryId, Kind.UPDATE_TAGS, null, tags.trim(), "更新画像标签",
                "将你原来的画像标签替换为：" + tags.trim(), null);
    }

    public Proposal proposeJoinTeam(String memoryId, Long teamId) {
        requirePositiveId(teamId);
        return propose(memoryId, Kind.JOIN_TEAM, teamId, null, "加入队伍",
                "以当前账号加入队伍 #" + teamId + "，仍须通过该队伍现有准入校验。", null);
    }

    public synchronized List<Proposal> list(Long userId, Long conversationId) {
        String memoryId = PartnerConversationIdentity.memoryId(userId, conversationId);
        removeExpired();
        return pendingActions.values().stream()
                .filter(action -> action.memoryId().equals(memoryId))
                .map(PendingAction::proposal).toList();
    }

    public String confirm(Long userId, Long conversationId, String actionId) {
        PendingAction action = consume(userId, conversationId, actionId);
        try {
            return execute(userId, action);
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            log.warn("AI待确认操作执行失败，类型：{}", action.kind(), exception);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR,
                    "操作暂未完成，请刷新页面检查实际状态；需要重试时请重新准备操作");
        }
    }

    private String execute(Long userId, PendingAction action) {
        switch (action.kind()) {
            case INVITE -> {
                partnerMatchingService.sendRequest(userId, action.targetId(), action.payload());
                return "伙伴邀请已发送";
            }
            case ACCEPT -> {
                partnerMatchingService.decideRequest(action.targetId(), userId, action.requestVersion(), true);
                return "匹配请求已接受";
            }
            case REJECT -> {
                partnerMatchingService.decideRequest(action.targetId(), userId, action.requestVersion(), false);
                return "匹配请求已拒绝";
            }
            case UPDATE_TAGS -> {
                userProfileService.updateUserTags(userId, action.payload());
                return "画像标签已更新";
            }
            case JOIN_TEAM -> {
                if (!teamService.joinTeam(action.targetId(), userId)) {
                    throw new BusinessException(ErrorCode.PARAMS_ERROR, "当前无法加入该队伍，请前往队伍页查看");
                }
                return "已加入队伍";
            }
            default -> throw new BusinessException(ErrorCode.PARAMS_ERROR, "无法确认此操作");
        }
    }

    public void dismiss(Long userId, Long conversationId, String actionId) {
        consume(userId, conversationId, actionId);
    }

    private synchronized Proposal propose(String memoryId, Kind kind, Long targetId, String payload,
                                          String title, String description, Long requestVersion) {
        Long userId = PartnerConversationIdentity.userId(memoryId);
        removeExpired();
        for (PendingAction action : pendingActions.values()) {
            if (action.memoryId().equals(memoryId) && action.kind() == kind
                    && java.util.Objects.equals(action.targetId(), targetId)
                    && java.util.Objects.equals(action.payload(), payload)
                    && java.util.Objects.equals(action.requestVersion(), requestVersion)) {
                return action.proposal();
            }
        }
        long userActions = pendingActions.values().stream().filter(action -> action.userId().equals(userId)).count();
        if (pendingActions.size() >= 1000 || userActions >= 10) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "待确认操作过多，请先确认或取消已有操作");
        }
        Proposal proposal = new Proposal(UUID.randomUUID().toString(), title, description, clock.instant().plus(LIFETIME));
        pendingActions.put(proposal.actionId(), new PendingAction(userId, memoryId, kind, targetId, payload, requestVersion, proposal));
        return proposal;
    }

    private synchronized PendingAction consume(Long userId, Long conversationId, String actionId) {
        String memoryId = PartnerConversationIdentity.memoryId(userId, conversationId);
        removeExpired();
        PendingAction action = pendingActions.get(actionId);
        if (action == null || !action.userId().equals(userId) || !action.memoryId().equals(memoryId)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "操作已失效或不属于当前会话，请重新发起");
        }
        pendingActions.remove(actionId);
        return action;
    }

    private void removeExpired() {
        Instant now = clock.instant();
        pendingActions.values().removeIf(action -> !action.proposal().expiresAt().isAfter(now));
    }

    private void requirePositiveId(Long resourceId) {
        if (resourceId == null || resourceId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "操作对象ID无效");
        }
    }

    public record Proposal(String actionId, String title, String description, Instant expiresAt) {
    }

    private record PendingAction(Long userId, String memoryId, Kind kind, Long targetId,
                                 String payload, Long requestVersion, Proposal proposal) {
    }

    private enum Kind { INVITE, ACCEPT, REJECT, UPDATE_TAGS, JOIN_TEAM }
}

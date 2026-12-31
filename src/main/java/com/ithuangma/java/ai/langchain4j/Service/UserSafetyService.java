package com.ithuangma.java.ai.langchain4j.Service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.BlockRequest;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.BlockView;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.Privacy;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.Relationship;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.ReportReceipt;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.ReportRequest;
import com.ithuangma.java.ai.langchain4j.entity.PairRelation;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.entity.UserBlock;
import com.ithuangma.java.ai.langchain4j.entity.UserPrivacySetting;
import com.ithuangma.java.ai.langchain4j.entity.UserReport;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.PairRelationMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserBlockMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserPrivacySettingMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserReportMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class UserSafetyService {
    private static final Privacy DEFAULT_PRIVACY = new Privacy(true, true, true, false, true);
    private static final Set<String> REPORT_TYPES = Set.of("profile", "harassment", "false_info", "advertising", "other");
    private final UserBlockMapper blocks;
    private final UserReportMapper reports;
    private final UserPrivacySettingMapper settings;
    private final UserMapper users;
    private final PairRelationMapper relations;
    private final AccountSecurityService accounts;

    public UserSafetyService(UserBlockMapper blocks, UserReportMapper reports, UserPrivacySettingMapper settings,
                             UserMapper users, PairRelationMapper relations, AccountSecurityService accounts) {
        this.blocks = blocks;
        this.reports = reports;
        this.settings = settings;
        this.users = users;
        this.relations = relations;
        this.accounts = accounts;
    }

    public Privacy privacy(Long userId) {
        requireId(userId);
        UserPrivacySetting setting = settings.selectOne(new QueryWrapper<UserPrivacySetting>().eq("user_id", userId));
        return setting == null ? DEFAULT_PRIVACY : new Privacy(
                Boolean.TRUE.equals(setting.getShowOnlineStatus()),
                Boolean.TRUE.equals(setting.getShowLastActiveTime()),
                Boolean.TRUE.equals(setting.getAllowStrangerMatch()), false,
                Boolean.TRUE.equals(setting.getAllowTeamInvite()));
    }

    @Transactional(rollbackFor = Exception.class)
    public Privacy updatePrivacy(Long userId, Privacy body) {
        accounts.requireActive(userId);
        if (body == null || body.showOnlineStatus() == null || body.showLastActiveTime() == null
                || body.allowStrangerMatch() == null || body.allowStrangerMessage() == null || body.allowTeamInvite() == null) {
            throw failure(ErrorCode.PARAMS_ERROR, "请完整填写隐私设置");
        }
        if (body.allowStrangerMessage()) {
            throw failure(ErrorCode.PARAMS_ERROR, "私聊功能尚未开放，不能开启陌生人私聊");
        }
        lockUser(userId);
        UserPrivacySetting setting = settings.selectOne(new QueryWrapper<UserPrivacySetting>().eq("user_id", userId));
        boolean creating = setting == null;
        if (creating) {
            setting = new UserPrivacySetting();
            setting.setUserId(userId);
        }
        setting.setShowOnlineStatus(body.showOnlineStatus());
        setting.setShowLastActiveTime(body.showLastActiveTime());
        setting.setAllowStrangerMatch(body.allowStrangerMatch());
        setting.setAllowStrangerMessage(false);
        setting.setAllowTeamInvite(body.allowTeamInvite());
        setting.setUpdateTime(LocalDateTime.now());
        int changed = creating ? settings.insert(setting) : settings.updateById(setting);
        requireSaved(changed);
        return body;
    }

    public List<BlockView> listBlocks(Long userId) {
        accounts.requireActive(userId);
        List<UserBlock> blocked = blocks.selectList(new QueryWrapper<UserBlock>()
                .eq("user_id", userId).orderByDesc("id"));
        if (blocked.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = new HashMap<>();
        users.selectList(new QueryWrapper<User>().select("id", "username")
                        .in("id", blocked.stream().map(UserBlock::getBlockedUserId).toList()))
                .forEach(user -> names.put(user.getId(), user.getUsername()));
        return blocked.stream().map(block -> new BlockView(block.getId(), block.getBlockedUserId(),
                names.getOrDefault(block.getBlockedUserId(), "用户"), block.getReason(), block.getCreateTime())).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void block(Long userId, BlockRequest body) {
        accounts.requireActive(userId);
        if (body == null) {
            throw failure(ErrorCode.PARAMS_ERROR, "请选择要拉黑的用户");
        }
        requireDifferentUsers(userId, body.targetUserId());
        String reason = body.reason() == null ? "" : body.reason().strip();
        if (reason.length() > 200) {
            throw failure(ErrorCode.PARAMS_ERROR, "拉黑原因最多200字");
        }
        lockParticipants(userId, body.targetUserId());
        if (blocks.selectCount(new QueryWrapper<UserBlock>().eq("user_id", userId)
                .eq("blocked_user_id", body.targetUserId())) > 0) {
            return;
        }
        UserBlock block = new UserBlock();
        block.setUserId(userId);
        block.setBlockedUserId(body.targetUserId());
        block.setReason(reason);
        block.setCreateTime(LocalDateTime.now());
        requireSaved(blocks.insert(block));
    }

    @Transactional(rollbackFor = Exception.class)
    public void unblock(Long userId, Long targetUserId) {
        accounts.requireActive(userId);
        requireDifferentUsers(userId, targetUserId);
        lockParticipants(userId, targetUserId);
        blocks.delete(new QueryWrapper<UserBlock>().eq("user_id", userId).eq("blocked_user_id", targetUserId));
    }

    @Transactional(rollbackFor = Exception.class)
    public ReportReceipt report(Long userId, ReportRequest body) {
        accounts.requireActive(userId);
        if (body == null) {
            throw failure(ErrorCode.PARAMS_ERROR, "请填写举报内容");
        }
        requireDifferentUsers(userId, body.reportedUserId());
        requireExistingUser(body.reportedUserId());
        String description = body.description() == null ? "" : body.description().strip();
        if (!REPORT_TYPES.contains(Objects.toString(body.reportType(), ""))
                || description.isBlank() || description.length() > 1000) {
            throw failure(ErrorCode.PARAMS_ERROR, "请选择举报类型，并填写1至1000字的举报说明");
        }
        UserReport report = new UserReport();
        report.setReporterId(userId);
        report.setReportedUserId(body.reportedUserId());
        report.setReportType(body.reportType());
        report.setDescription(description);
        report.setStatus("pending");
        report.setCreateTime(LocalDateTime.now());
        report.setUpdateTime(report.getCreateTime());
        requireSaved(reports.insert(report));
        return new ReportReceipt(report.getId(), report.getStatus());
    }

    public Relationship relationship(Long userId, Long targetUserId) {
        accounts.requireActive(userId);
        requireDifferentUsers(userId, targetUserId);
        requireExistingUser(targetUserId);
        boolean blockedByMe = blocks.selectCount(new QueryWrapper<UserBlock>()
                .eq("user_id", userId).eq("blocked_user_id", targetUserId)) > 0;
        boolean active = accounts.isActive(targetUserId);
        boolean allowed = active && !isBlocked(userId, targetUserId);
        Privacy targetPrivacy = privacy(targetUserId);
        boolean related = hasRelation(userId, targetUserId, List.of("accepted", "pending", "blocked"));
        return new Relationship(blockedByMe, allowed, allowed && !related && targetPrivacy.allowStrangerMatch(),
                allowed && targetPrivacy.allowTeamInvite(), active);
    }

    public boolean isBlocked(Long userId, Long targetUserId) {
        requireDifferentUsers(userId, targetUserId);
        return blocks.selectCount(new QueryWrapper<UserBlock>().and(direction -> direction
                .eq("user_id", userId).eq("blocked_user_id", targetUserId)
                .or().eq("user_id", targetUserId).eq("blocked_user_id", userId))) > 0;
    }

    public Set<Long> blockedUserIds(Long userId) {
        requireId(userId);
        Set<Long> excluded = new HashSet<>();
        blocks.selectList(new QueryWrapper<UserBlock>().and(direction -> direction
                        .eq("user_id", userId).or().eq("blocked_user_id", userId)))
                .forEach(block -> excluded.add(userId.equals(block.getUserId()) ? block.getBlockedUserId() : block.getUserId()));
        return excluded;
    }

    public List<Long> eligibleRecommendationIds(Long userId, Collection<Long> candidateIds) {
        accounts.requireActive(userId);
        Set<Long> excluded = blockedUserIds(userId);
        List<Long> distinct = candidateIds.stream().filter(Objects::nonNull)
                .filter(candidateId -> candidateId > 0 && !candidateId.equals(userId) && !excluded.contains(candidateId))
                .distinct().toList();
        if (distinct.isEmpty()) {
            return List.of();
        }
        Set<Long> active = new HashSet<>();
        users.selectList(new QueryWrapper<User>().select("id").in("id", distinct).eq("account_status", "active"))
                .forEach(user -> active.add(user.getId()));
        settings.selectList(new QueryWrapper<UserPrivacySetting>().in("user_id", distinct).eq("allow_stranger_match", false))
                .forEach(setting -> active.remove(setting.getUserId()));
        return distinct.stream().filter(active::contains).toList();
    }

    public void requireInteraction(Long userId, Long targetUserId) {
        requireDifferentUsers(userId, targetUserId);
        accounts.requireActive(userId);
        if (!accounts.isActive(targetUserId) || isBlocked(userId, targetUserId)) {
            throw failure(ErrorCode.FORBIDDEN, "当前无法与该用户互动");
        }
    }

    public void requireMatch(Long fromUserId, Long toUserId) {
        requireInteraction(fromUserId, toUserId);
        if (!privacy(toUserId).allowStrangerMatch()
                && !hasRelation(fromUserId, toUserId, List.of("accepted"))) {
            throw failure(ErrorCode.FORBIDDEN, "对方暂不接受陌生人匹配请求");
        }
    }

    public void requireTeamInvite(Long userId, Long targetUserId) {
        requireInteraction(userId, targetUserId);
        if (!privacy(targetUserId).allowTeamInvite()) {
            throw failure(ErrorCode.FORBIDDEN, "对方暂不接受队伍邀请");
        }
    }

    private boolean hasRelation(Long userId, Long targetUserId, List<String> statuses) {
        return relations.selectCount(new QueryWrapper<PairRelation>().in("status", statuses).and(direction -> direction
                .eq("from_user_id", userId).eq("to_user_id", targetUserId)
                .or().eq("from_user_id", targetUserId).eq("to_user_id", userId))) > 0;
    }

    private void lockParticipants(Long userId, Long targetUserId) {
        lockUser(Math.min(userId, targetUserId));
        lockUser(Math.max(userId, targetUserId));
    }

    private void lockUser(Long userId) {
        if (users.selectOne(new QueryWrapper<User>().select("id").eq("id", userId).last("FOR UPDATE")) == null) {
            throw failure(ErrorCode.PARAMS_ERROR, "用户不存在");
        }
    }

    private void requireExistingUser(Long userId) {
        requireId(userId);
        if (users.selectCount(new QueryWrapper<User>().eq("id", userId)) == 0) {
            throw failure(ErrorCode.PARAMS_ERROR, "用户不存在");
        }
    }

    private void requireDifferentUsers(Long userId, Long targetUserId) {
        requireId(userId);
        requireId(targetUserId);
        if (userId.equals(targetUserId)) {
            throw failure(ErrorCode.PARAMS_ERROR, "不能对自己执行此操作");
        }
    }

    private void requireId(Long userId) {
        if (userId == null || userId <= 0) {
            throw failure(ErrorCode.PARAMS_ERROR, "用户ID无效");
        }
    }

    private void requireSaved(int changed) {
        if (changed != 1) {
            throw failure(ErrorCode.SYSTEM_ERROR, "安全设置保存失败，请重试");
        }
    }

    private BusinessException failure(ErrorCode code, String message) {
        return new BusinessException(message, code.getCode(), "");
    }
}

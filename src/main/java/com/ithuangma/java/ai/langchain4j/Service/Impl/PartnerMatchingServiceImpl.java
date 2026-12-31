package com.ithuangma.java.ai.langchain4j.Service.Impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ithuangma.java.ai.langchain4j.Service.NotificationService;
import com.ithuangma.java.ai.langchain4j.Service.PartnerMatchingService;
import com.ithuangma.java.ai.langchain4j.Service.UserSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.FriendGroupMember;
import com.ithuangma.java.ai.langchain4j.entity.PairRelation;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.entity.UserProfile;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.FriendGroupMemberMapper;
import com.ithuangma.java.ai.langchain4j.mapper.PairRelationMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserProfileMapper;
import com.ithuangma.java.ai.langchain4j.matching.MatchResult;
import com.ithuangma.java.ai.langchain4j.matching.MultiDimensionMatcher;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class PartnerMatchingServiceImpl implements PartnerMatchingService {

    @Autowired
    private PairRelationMapper pairRelationMapper;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private FriendGroupMemberMapper friendGroupMemberMapper;

    @Autowired
    private UserProfileMapper userProfileMapper;

    @Autowired
    private MultiDimensionMatcher multiDimensionMatcher;

    @Autowired
    private EmbeddingModel embeddingModel;

    @Autowired
    private EmbeddingStore<TextSegment> embeddingStore;

    @Autowired
    private UserSafetyService userSafetyService;

    @Autowired
    private ContentSafetyService contentSafetyService;

    @Override
    public List<PartnerCandidate> findPotentialPartners(Long userId, String matchType, int limit) {
        UserProfile myProfile = userProfileMapper.selectOne(
                new QueryWrapper<UserProfile>().eq("user_id", userId));

        if (myProfile == null) {
            return List.of();
        }

        // 1. 获取已有关联的用户ID（排除已有关系的用户）
        Set<Long> excludedUserIds = getRelatedUserIds(userId);
        excludedUserIds.addAll(userSafetyService.blockedUserIds(userId));

        // 2. 用向量搜索获取候选（快速预筛）
        String profileDesc = buildPartnerQueryText(myProfile);
        Embedding queryEmbedding = embeddingModel.embed(profileDesc).content();

        EmbeddingSearchRequest searchRequest = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .maxResults(limit * 3)
                .filter(MetadataFilterBuilder.metadataKey("type").isEqualTo("user"))
                .build();

        EmbeddingSearchResult<TextSegment> searchResult = embeddingStore.search(searchRequest);
        List<EmbeddingMatch<TextSegment>> matches = searchResult.matches();

        // 3. 提取候选用户ID
        List<Long> candidateIds = matches.stream()
                .map(m -> {
                    TextSegment seg = m.embedded();
                    if (seg == null) return null;
                    String uid = seg.metadata().getString("user_id");
                    if (uid == null || uid.isBlank()) return null;
                    try { return Long.parseLong(uid); }
                    catch (NumberFormatException e) { return null; }
                })
                .filter(id -> id != null && !id.equals(userId) && !excludedUserIds.contains(id))
                .distinct()
                .collect(Collectors.toList());

        candidateIds = userSafetyService.eligibleRecommendationIds(userId, candidateIds);
        if (candidateIds.isEmpty()) return List.of();

        // 4. 获取完整用户画像，多维评分排序
        List<UserProfile> candidates = userProfileMapper.selectList(
                new QueryWrapper<UserProfile>().in("user_id", candidateIds));

        List<PartnerCandidate> scored = new ArrayList<>();
        for (UserProfile candidate : candidates) {
            MatchResult result = multiDimensionMatcher.scorePartnerMatch(myProfile, candidate, matchType);
            Map<String, Double> dimMap = new LinkedHashMap<>();
            result.getDimensionScores().forEach(d -> dimMap.put(d.getName(), d.getScore()));

            scored.add(new PartnerCandidate(candidate, result.getOverallScore(), dimMap));
        }

        scored.sort((a, b) -> Double.compare(b.getMatchScore(), a.getMatchScore()));

        // 打印推荐日志
        System.out.println("=== 伙伴推荐 (" + matchType + ") 用户-" + userId + " ===");
        for (int i = 0; i < Math.min(limit, scored.size()); i++) {
            PartnerCandidate pc = scored.get(i);
            System.out.println("第" + (i + 1) + "名: userId=" + pc.getUserProfile().getUserId()
                    + " | 综合分: " + String.format("%.2f", pc.getMatchScore()));
            pc.getDimensionScores().forEach((k, v) ->
                    System.out.println("    " + k + ": " + String.format("%.2f", v)));
        }
        System.out.println("========================");

        return scored.stream().limit(limit).collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PairRelation sendRequest(Long fromUserId, Long toUserId, String message) {
        requireUserId(fromUserId);
        if (toUserId == null || toUserId <= 0 || (message != null && message.length() > 500)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配请求参数无效");
        }
        if (fromUserId.equals(toUserId)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "不能向自己发送匹配请求");
        }

        lockRequestParticipants(fromUserId, toUserId);
        userSafetyService.requireMatch(fromUserId, toUserId);
        message = contentSafetyService.filter(message, "matching-request");
        List<PairRelation> relations = findRelationsBetween(fromUserId, toUserId);
        if (relations.stream().anyMatch(relation -> "accepted".equals(relation.getStatus()))) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "你们已经是伙伴了，无需重复邀请");
        }
        PairRelation pending = relations.stream()
                .filter(relation -> "pending".equals(relation.getStatus()))
                .findFirst().orElse(null);
        if (pending != null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, fromUserId.equals(pending.getFromUserId())
                    ? "已发送过匹配请求，请等待对方回应" : "对方已向你发送邀请，请先处理收到的请求");
        }
        if (relations.stream().anyMatch(relation -> !"rejected".equals(relation.getStatus())
                && !"cancelled".equals(relation.getStatus()))) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "当前关系无法重新发送匹配请求");
        }
        PairRelation existing = relations.stream()
                .filter(relation -> fromUserId.equals(relation.getFromUserId()))
                .findFirst().orElse(relations.isEmpty() ? null : relations.get(0));
        if (existing != null) {
            Long requestVersion = existing.getRequestVersion();
            if (requestVersion == null || requestVersion <= 0 || requestVersion == Long.MAX_VALUE) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配请求版本无效，请刷新后重试");
            }
            int updated = pairRelationMapper.update(null, new UpdateWrapper<PairRelation>()
                    .eq("id", existing.getId())
                    .eq("status", existing.getStatus())
                    .eq("from_user_id", existing.getFromUserId())
                    .eq("to_user_id", existing.getToUserId())
                    .eq("request_version", requestVersion)
                    .set("from_user_id", fromUserId)
                    .set("to_user_id", toUserId)
                    .set("status", "pending")
                    .set("message", message)
                    .setSql("request_version = request_version + 1"));
            if (updated != 1) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配状态已变化，请刷新后重试");
            }
            notificationService.markMatchRequestAsRead(existing.getId(), existing.getToUserId());
            existing.setFromUserId(fromUserId);
            existing.setToUserId(toUserId);
            existing.setStatus("pending");
            existing.setMessage(message);
            existing.setRequestVersion(requestVersion + 1);
            notifyMatchRequest(existing);
            return existing;
        }

        PairRelation relation = PairRelation.builder()
                .fromUserId(fromUserId)
                .toUserId(toUserId)
                .status("pending")
                .matchType("friend")
                .message(message)
                .requestVersion(1L)
                .build();
        if (pairRelationMapper.insert(relation) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "匹配请求保存失败");
        }
        notifyMatchRequest(relation);
        return relation;
    }

    @Override
    public PairRelation getPendingRequestForConfirmation(Long requestId, Long userId) {
        requireUserId(userId);
        if (requestId == null || requestId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配关系ID无效");
        }
        PairRelation relation = pairRelationMapper.selectById(requestId);
        if (relation == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配关系不存在");
        }
        requirePendingReceiver(relation, userId);
        if (relation.getRequestVersion() == null || relation.getRequestVersion() <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配请求版本无效，请刷新后重试");
        }
        return relation;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PairRelation decideRequest(Long requestId, Long userId, Long expectedVersion, boolean accept) {
        PairRelation relation = requireRelation(requestId, userId);
        requirePendingReceiver(relation, userId);
        if (expectedVersion == null || expectedVersion <= 0
                || !expectedVersion.equals(relation.getRequestVersion())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配请求已更新，请刷新后重新确认");
        }
        return accept ? acceptLockedRequest(relation, userId) : rejectLockedRequest(relation, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PairRelation acceptRequest(Long requestId, Long userId) {
        return acceptLockedRequest(requireRelation(requestId, userId), userId);
    }

    private PairRelation acceptLockedRequest(PairRelation relation, Long userId) {
        if (!userId.equals(relation.getToUserId())) {
            throw new BusinessException(ErrorCode.NO_AUTH, "只能接受发给自己的匹配请求");
        }
        userSafetyService.requireMatch(relation.getFromUserId(), relation.getToUserId());
        if (findRelationsBetween(relation.getFromUserId(), relation.getToUserId()).stream()
                .anyMatch(existing -> !existing.getId().equals(relation.getId())
                        && ("accepted".equals(existing.getStatus()) || "blocked".equals(existing.getStatus())))) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "双方已存在伙伴关系或受限关系，无法重复接受邀请");
        }
        changeStatus(relation, "pending", "accepted");
        notificationService.markMatchRequestAsRead(relation.getId(), relation.getToUserId());
        notificationService.createNotification(relation.getFromUserId(), NotificationService.MATCH_ACCEPTED,
                "匹配请求已接受", getDisplayName(relation.getToUserId()) + "接受了你的匹配请求，你们已成为伙伴。",
                "partner", relation.getToUserId());
        notificationService.createNotification(relation.getToUserId(), NotificationService.PARTNER_CREATED,
                "新伙伴已建立", "你与" + getDisplayName(relation.getFromUserId()) + "已成为伙伴。",
                "partner", relation.getFromUserId());
        return relation;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PairRelation rejectRequest(Long requestId, Long userId) {
        return rejectLockedRequest(requireRelation(requestId, userId), userId);
    }

    private PairRelation rejectLockedRequest(PairRelation relation, Long userId) {
        if (!userId.equals(relation.getToUserId())) {
            throw new BusinessException(ErrorCode.NO_AUTH, "只能拒绝发给自己的匹配请求");
        }
        changeStatus(relation, "pending", "rejected");
        notificationService.markMatchRequestAsRead(relation.getId(), relation.getToUserId());
        notificationService.createNotification(relation.getFromUserId(), NotificationService.MATCH_REJECTED,
                "匹配请求已拒绝", getDisplayName(relation.getToUserId()) + "拒绝了你的匹配请求。",
                "partner", relation.getToUserId());
        return relation;
    }

    @Override
    public List<MatchedPartner> getMyMatches(Long userId) {
        // 查找所有已接受的匹配关系
        List<PairRelation> relations = pairRelationMapper.selectList(
                new QueryWrapper<PairRelation>()
                        .eq("status", "accepted")
                        .and(w -> w.eq("from_user_id", userId).or().eq("to_user_id", userId)));

        return relations.stream()
                .map(r -> {
                    Long partnerId = r.getFromUserId().equals(userId) ? r.getToUserId() : r.getFromUserId();
                    return new MatchedPartner(r.getId(), partnerId, r.getMatchType(), r.getMessage());
                })
                .collect(Collectors.toList());
    }

    @Override
    public List<PairRelation> getPendingRequests(Long userId) {
        return pairRelationMapper.selectList(
                new QueryWrapper<PairRelation>()
                        .eq("to_user_id", userId)
                        .eq("status", "pending"));
    }

    @Override
    public List<PairRelation> getSentRequests(Long userId) {
        return pairRelationMapper.selectList(
                new QueryWrapper<PairRelation>()
                        .eq("from_user_id", userId)
                        .eq("status", "pending"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelRequest(Long requestId, Long userId) {
        PairRelation relation = requireRelation(requestId, userId);
        if (!userId.equals(relation.getFromUserId())) {
            throw new BusinessException(ErrorCode.NO_AUTH, "只能取消自己发出的请求");
        }
        changeStatus(relation, "pending", "cancelled");
        notificationService.markMatchRequestAsRead(requestId, relation.getToUserId());
        notificationService.createNotification(relation.getToUserId(), NotificationService.MATCH_CANCELLED,
                "匹配请求已取消", getDisplayName(relation.getFromUserId()) + "取消了发给你的匹配请求。",
                "partner", relation.getFromUserId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unmatch(Long relationId, Long userId) {
        PairRelation relation = requireRelation(relationId, userId);
        boolean isParticipant = userId.equals(relation.getFromUserId()) || userId.equals(relation.getToUserId());
        if (!isParticipant) {
            throw new BusinessException(ErrorCode.NO_AUTH, "无权操作此匹配");
        }
        changeStatus(relation, "accepted", "cancelled");
        friendGroupMemberMapper.delete(new QueryWrapper<FriendGroupMember>().eq("relation_id", relationId));
        Long partnerUserId = userId.equals(relation.getFromUserId()) ? relation.getToUserId() : relation.getFromUserId();
        notificationService.createNotification(partnerUserId, NotificationService.PARTNER_REMOVED,
                "伙伴关系已解除", getDisplayName(userId) + "已与你解除伙伴关系。",
                "partner", userId);
    }

    private void requireUserId(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN);
        }
    }

    private void requirePendingReceiver(PairRelation relation, Long userId) {
        if (!userId.equals(relation.getToUserId())) {
            throw new BusinessException(ErrorCode.NO_AUTH, "只能处理发给自己的匹配请求");
        }
        if (!"pending".equals(relation.getStatus())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配状态已变化，请刷新后重试");
        }
    }

    private PairRelation requireRelation(Long relationId, Long userId) {
        requireUserId(userId);
        if (relationId == null || relationId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配关系ID无效");
        }
        PairRelation relation = pairRelationMapper.selectById(relationId);
        if (relation == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配关系不存在");
        }
        if (!userId.equals(relation.getFromUserId()) && !userId.equals(relation.getToUserId())) {
            throw new BusinessException(ErrorCode.NO_AUTH, "无权操作此匹配");
        }
        lockRequestParticipants(relation.getFromUserId(), relation.getToUserId());
        relation = pairRelationMapper.selectOne(new QueryWrapper<PairRelation>()
                .eq("id", relationId)
                .last("FOR UPDATE"));
        if (relation == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配关系不存在");
        }
        if (!userId.equals(relation.getFromUserId()) && !userId.equals(relation.getToUserId())) {
            throw new BusinessException(ErrorCode.NO_AUTH, "无权操作此匹配");
        }
        return relation;
    }

    private void changeStatus(PairRelation relation, String expectedStatus, String newStatus) {
        if (!expectedStatus.equals(relation.getStatus())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配状态已变化，请刷新后重试");
        }
        int updated = pairRelationMapper.update(null, new UpdateWrapper<PairRelation>()
                .eq("id", relation.getId())
                .eq("status", expectedStatus)
                .eq("from_user_id", relation.getFromUserId())
                .eq("to_user_id", relation.getToUserId())
                .eq("request_version", relation.getRequestVersion())
                .set("status", newStatus));
        if (updated != 1) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配状态已变化，请刷新后重试");
        }
        relation.setStatus(newStatus);
    }

    private void lockRequestParticipants(Long fromUserId, Long toUserId) {
        Long firstUserId = Math.min(fromUserId, toUserId);
        Long secondUserId = Math.max(fromUserId, toUserId);
        for (Long participantId : List.of(firstUserId, secondUserId)) {
            User participant = userMapper.selectOne(new QueryWrapper<User>()
                    .select("id")
                    .eq("id", participantId)
                    .last("FOR UPDATE"));
            if (participant == null) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配用户不存在");
            }
        }
    }

    private void notifyMatchRequest(PairRelation relation) {
        notificationService.createNotification(relation.getToUserId(), NotificationService.MATCH_REQUEST,
                "收到匹配请求", getDisplayName(relation.getFromUserId()) + "向你发送了匹配请求。",
                "match_request", relation.getId());
    }

    private String getDisplayName(Long userId) {
        User user = userMapper.selectOne(new QueryWrapper<User>()
                .select("id", "username")
                .eq("id", userId));
        return user == null || user.getUsername() == null || user.getUsername().isBlank()
                ? "用户" : user.getUsername();
    }

    // ==================== 内部方法 ====================

    /**
     * 获取与当前用户已有关联的用户ID集合（排除这些用户不出现在推荐中）
     */
    private Set<Long> getRelatedUserIds(Long userId) {
        List<PairRelation> relations = pairRelationMapper.selectList(
                new QueryWrapper<PairRelation>()
                        .in("status", List.of("pending", "accepted", "blocked"))
                        .and(w -> w.eq("from_user_id", userId).or().eq("to_user_id", userId)));

        Set<Long> excluded = new HashSet<>();
        for (PairRelation r : relations) {
            if (r.getFromUserId().equals(userId)) {
                excluded.add(r.getToUserId());
            } else {
                excluded.add(r.getFromUserId());
            }
        }
        return excluded;
    }

    /**
     * 查找两个用户之间是否已存在匹配关系
     */
    private List<PairRelation> findRelationsBetween(Long firstUserId, Long secondUserId) {
        return pairRelationMapper.selectList(
                new QueryWrapper<PairRelation>()
                        .and(direction -> direction.eq("from_user_id", firstUserId).eq("to_user_id", secondUserId)
                                .or().eq("from_user_id", secondUserId).eq("to_user_id", firstUserId))
                        .orderByDesc("id")
                        .last("FOR UPDATE"));
    }

    /**
     * 构建伙伴匹配的查询文本
     */
    private String buildPartnerQueryText(UserProfile profile) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户画像信息：\n");
        if (profile.getMbtiType() != null) sb.append("MBTI类型：").append(profile.getMbtiType()).append("\n");
        if (profile.getTags() != null) sb.append("标签：").append(profile.getTags()).append("\n");
        if (profile.getInterests() != null) sb.append("兴趣爱好：").append(profile.getInterests()).append("\n");
        if (profile.getPreferences() != null) sb.append("偏好设置：").append(profile.getPreferences()).append("\n");
        if (profile.getPersonalityTraits() != null) sb.append("性格特征：").append(profile.getPersonalityTraits()).append("\n");
        if (profile.getCommunicationStyle() != null) sb.append("沟通风格：").append(profile.getCommunicationStyle()).append("\n");
        return sb.toString();
    }
}

package com.ithuangma.java.ai.langchain4j.Service.Impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ithuangma.java.ai.langchain4j.Service.NotificationService;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.Notification;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.NotificationMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
public class NotificationServiceImpl implements NotificationService {
    private static final Set<String> NOTIFICATION_TYPES = Set.of(
            MATCH_REQUEST, MATCH_ACCEPTED, MATCH_REJECTED, MATCH_CANCELLED,
            PARTNER_CREATED, PARTNER_REMOVED, TEAM_JOINED, TEAM_ACTIVITY);
    private static final Set<String> TARGET_TYPES = Set.of("team", "match_request", "partner");

    private final NotificationMapper notificationMapper;

    public NotificationServiceImpl(NotificationMapper notificationMapper) {
        this.notificationMapper = notificationMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public NotificationPage getNotifications(Long userId, int page, int size, boolean unreadOnly) {
        requireUserId(userId);
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "页码必须大于零，每页数量必须在1到100之间");
        }

        long total = notificationMapper.selectCount(ownedQuery(userId, unreadOnly));
        long offset = (page - 1L) * size;
        List<Notification> records = notificationMapper.selectList(ownedQuery(userId, unreadOnly)
                .orderByDesc("create_time", "id")
                .last("LIMIT " + size + " OFFSET " + offset));
        long unreadCount = notificationMapper.selectCount(ownedQuery(userId, true));
        return new NotificationPage(records, total, unreadCount);
    }

    @Override
    @Transactional(readOnly = true)
    public long getUnreadCount(Long userId) {
        requireUserId(userId);
        return notificationMapper.selectCount(ownedQuery(userId, true));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markAsRead(Long notificationId, Long userId) {
        requireUserId(userId);
        requireTargetId(notificationId);
        if (notificationMapper.selectCount(ownedQuery(userId, false).eq("id", notificationId)) == 0) {
            throw new BusinessException(ErrorCode.NO_AUTH, "通知不存在或无权操作");
        }
        notificationMapper.update(null, new UpdateWrapper<Notification>()
                .eq("id", notificationId)
                .eq("user_id", userId)
                .eq("is_read", false)
                .set("is_read", true));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markAllAsRead(Long userId) {
        requireUserId(userId);
        notificationMapper.update(null, new UpdateWrapper<Notification>()
                .eq("user_id", userId)
                .eq("is_read", false)
                .set("is_read", true));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markMatchRequestAsRead(Long requestId, Long userId) {
        requireUserId(userId);
        requireTargetId(requestId);
        notificationMapper.update(null, new UpdateWrapper<Notification>()
                .eq("user_id", userId)
                .eq("type", MATCH_REQUEST)
                .eq("target_type", "match_request")
                .eq("target_id", requestId)
                .eq("is_read", false)
                .set("is_read", true));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createNotification(Long userId, String type, String title, String content,
                                   String targetType, Long targetId) {
        requireUserId(userId);
        requireTargetId(targetId);
        if (type == null || !NOTIFICATION_TYPES.contains(type)
                || targetType == null || !TARGET_TYPES.contains(targetType)
                || title == null || title.isBlank() || content == null || content.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "通知参数无效");
        }
        Notification notification = Notification.builder()
                .userId(userId)
                .type(type)
                .title(title)
                .content(content)
                .targetType(targetType)
                .targetId(targetId)
                .isRead(false)
                .createTime(LocalDateTime.now())
                .build();
        if (notificationMapper.insert(notification) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "通知保存失败");
        }
    }

    private QueryWrapper<Notification> ownedQuery(Long userId, boolean unreadOnly) {
        return new QueryWrapper<Notification>()
                .eq("user_id", userId)
                .eq(unreadOnly, "is_read", false);
    }

    private void requireUserId(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN);
        }
    }

    private void requireTargetId(Long targetId) {
        if (targetId == null || targetId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "通知或目标ID无效");
        }
    }
}

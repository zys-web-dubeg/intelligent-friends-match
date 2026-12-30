package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.entity.Notification;

import java.util.List;

public interface NotificationService {
    String MATCH_REQUEST = "MATCH_REQUEST";
    String MATCH_ACCEPTED = "MATCH_ACCEPTED";
    String MATCH_REJECTED = "MATCH_REJECTED";
    String MATCH_CANCELLED = "MATCH_CANCELLED";
    String PARTNER_CREATED = "PARTNER_CREATED";
    String PARTNER_REMOVED = "PARTNER_REMOVED";
    String TEAM_JOINED = "TEAM_JOINED";
    String TEAM_ACTIVITY = "TEAM_ACTIVITY";

    NotificationPage getNotifications(Long userId, int page, int size, boolean unreadOnly);

    long getUnreadCount(Long userId);

    void markAsRead(Long notificationId, Long userId);

    void markAllAsRead(Long userId);

    void markMatchRequestAsRead(Long requestId, Long userId);

    void createNotification(Long userId, String type, String title, String content,
                            String targetType, Long targetId);

    record NotificationPage(List<Notification> records, long total, long unreadCount) {
    }
}

package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.NotificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public Result<NotificationService.NotificationPage> getNotifications(
            @RequestAttribute(value = "userId", required = false) Long userId,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "unreadOnly", defaultValue = "false") boolean unreadOnly) {
        return Result.ok(notificationService.getNotifications(userId, page, size, unreadOnly));
    }

    @GetMapping("/unread-count")
    public Result<Long> getUnreadCount(
            @RequestAttribute(value = "userId", required = false) Long userId) {
        return Result.ok(notificationService.getUnreadCount(userId));
    }

    @PutMapping("/{id}/read")
    public Result<Void> markAsRead(
            @PathVariable("id") Long id,
            @RequestAttribute(value = "userId", required = false) Long userId) {
        notificationService.markAsRead(id, userId);
        return Result.ok(null);
    }

    @PutMapping("/read-all")
    public Result<Void> markAllAsRead(
            @RequestAttribute(value = "userId", required = false) Long userId) {
        notificationService.markAllAsRead(userId);
        return Result.ok(null);
    }
}

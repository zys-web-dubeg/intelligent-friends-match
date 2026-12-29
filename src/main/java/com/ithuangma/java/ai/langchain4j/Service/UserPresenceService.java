package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.dto.PublicUserDto;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Service
@Slf4j
public class UserPresenceService {
    private final UserMapper userMapper;
    private final Clock clock;
    private final Map<Long, Set<String>> connections = new HashMap<>();

    @Autowired
    public UserPresenceService(UserMapper userMapper) {
        this(userMapper, Clock.systemDefaultZone());
    }

    UserPresenceService(UserMapper userMapper, Clock clock) {
        this.userMapper = userMapper;
        this.clock = clock;
    }

    public synchronized void touchActive(Long userId) {
        writePresence(userId, "online");
    }

    public synchronized void connected(Long userId, String connectionId) {
        connections.computeIfAbsent(userId, ignored -> new HashSet<>()).add(connectionId);
        writePresence(userId, "online");
    }

    public synchronized void disconnected(Long userId, String connectionId) {
        Set<String> userConnections = connections.get(userId);
        if (userConnections == null || !userConnections.remove(connectionId)) {
            return;
        }
        if (userConnections.isEmpty()) {
            connections.remove(userId);
            writePresence(userId, "offline");
        }
    }

    public synchronized PublicUserDto toPublicUser(User user) {
        if ("invisible".equals(user.getOnlineStatus())) {
            return new PublicUserDto(user.getId(), user.getUsername(), "offline", null);
        }
        LocalDateTime activeTime = user.getLastActiveTime();
        boolean online = connections.containsKey(user.getId())
                || ("online".equals(user.getOnlineStatus()) && activeTime != null
                && activeTime.isAfter(LocalDateTime.now(clock).minusMinutes(2)));
        return new PublicUserDto(user.getId(), user.getUsername(), online ? "online" : "offline",
                activeTime == null ? null : activeTime.atZone(clock.getZone()).toOffsetDateTime());
    }

    private void writePresence(Long userId, String status) {
        if (userId == null || userId <= 0) {
            return;
        }
        try {
            userMapper.updatePresence(userId, status, LocalDateTime.now(clock));
        } catch (RuntimeException exception) {
            log.warn("更新用户 {} 的在线状态失败", userId, exception);
        }
    }
}

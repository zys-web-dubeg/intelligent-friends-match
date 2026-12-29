package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserPresenceServiceTest {
    private final UserMapper userMapper = mock(UserMapper.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-29T08:00:00Z"), ZoneOffset.UTC);
    private final UserPresenceService presence = new UserPresenceService(userMapper, clock);
    private final LocalDateTime now = LocalDateTime.now(clock);

    @Test
    void authenticatedActivityUpdatesStatusAndTimestamp() {
        presence.touchActive(8L);
        verify(userMapper).updatePresence(8L, "online", now);
    }

    @Test
    void onlyTheLastConnectionClosingMarksUserOffline() {
        presence.connected(8L, "first");
        presence.connected(8L, "second");
        clearInvocations(userMapper);
        presence.disconnected(8L, "first");
        verifyNoInteractions(userMapper);
        assertEquals("online", presence.toPublicUser(user("offline", null)).onlineStatus());
        presence.disconnected(8L, "second");
        verify(userMapper).updatePresence(8L, "offline", now);
        clearInvocations(userMapper);
        presence.disconnected(8L, "second");
        verifyNoInteractions(userMapper);
    }

    @Test
    void staleDatabaseStatusExpiresButActiveConnectionsRemainOnline() {
        User user = user("online", now.minusMinutes(3));
        assertEquals("offline", presence.toPublicUser(user).onlineStatus());
        presence.connected(8L, "open");
        assertEquals("online", presence.toPublicUser(user).onlineStatus());
    }

    @Test
    void recentActivityAndExplicitDisconnectHaveDifferentStates() {
        assertEquals("online", presence.toPublicUser(user("online", now.minusSeconds(30))).onlineStatus());
        assertEquals("offline", presence.toPublicUser(user("offline", now)).onlineStatus());
        assertEquals("offline", presence.toPublicUser(user(null, null)).onlineStatus());
    }

    @Test
    void hiddenPresenceDoesNotExposeActivityEvenWithAnOpenConnection() {
        presence.connected(8L, "hidden");
        var publicUser = presence.toPublicUser(user("invisible", now));
        assertEquals("offline", publicUser.onlineStatus());
        assertNull(publicUser.lastActiveTime());
    }

    @Test
    void presenceWriteFailureDoesNotBreakAuthenticatedRequestsOrConnectionCleanup() {
        doThrow(new IllegalStateException("database unavailable"))
                .when(userMapper).updatePresence(anyLong(), anyString(), any());
        assertDoesNotThrow(() -> presence.touchActive(8L));
        assertDoesNotThrow(() -> presence.connected(8L, "open"));
        assertDoesNotThrow(() -> presence.disconnected(8L, "open"));
        assertEquals("offline", presence.toPublicUser(user("offline", null)).onlineStatus());
    }

    private User user(String status, LocalDateTime activeTime) {
        User user = new User();
        user.setId(8L);
        user.setUsername("测试伙伴");
        user.setOnlineStatus(status);
        user.setLastActiveTime(activeTime);
        return user;
    }
}

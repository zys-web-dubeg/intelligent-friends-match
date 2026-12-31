package com.ithuangma.java.ai.langchain4j.websocket;

import org.junit.jupiter.api.Test;
import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.Story.ChatSession;
import com.ithuangma.java.ai.langchain4j.Story.ChatMessage;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import jakarta.websocket.Session;
import jakarta.websocket.RemoteEndpoint;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class TeamChatWebSocketTest {
    @Test
    void authenticatedConnectionTracksPresenceAndPreservesEmojiInStoredMessages() throws Exception {
        MongoTemplate mongo = mock(MongoTemplate.class);
        UserPresenceService presence = mock(UserPresenceService.class);
        TeamChatWebSocket socket = socket(mongo, presence);
        Session session = session(8L);
        socket.onOpen(session, "6201", "8");
        try {
            verify(presence).connected(8L, "connection-8");
            socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"一起学习😀🎉❤️\"}", session);
            ArgumentCaptor<Update> stored = ArgumentCaptor.forClass(Update.class);
            verify(mongo).upsert(any(Query.class), stored.capture(), eq(ChatSession.class), eq("chat_sessions"));
            ChatMessage message = (ChatMessage) stored.getValue().getUpdateObject()
                    .get("$push", org.bson.Document.class).get("messages");
            assertEquals("一起学习😀🎉❤️", message.getContent());
            verify(presence).touchActive(8L);
            verify(session.getBasicRemote()).sendText(contains("一起学习😀🎉❤️"));
        } finally {
            socket.onClose();
        }
        verify(presence).disconnected(8L, "connection-8");
    }

    @Test
    void emptyAndOversizedMessagesAreRejectedBeforePersistence() throws Exception {
        MongoTemplate mongo = mock(MongoTemplate.class);
        TeamChatWebSocket socket = socket(mongo, mock(UserPresenceService.class));
        Session session = session(8L);
        socket.onOpen(session, "6202", "8");
        try {
            socket.onMessage("{\"content\":\"   \"}", session);
            socket.onMessage("{\"content\":\"" + "😀".repeat(2001) + "\"}", session);
            verifyNoInteractions(mongo);
            ArgumentCaptor<String> replies = ArgumentCaptor.forClass(String.class);
            verify(session.getBasicRemote(), times(4)).sendText(replies.capture());
            assertTrue(replies.getAllValues().get(2).contains("ERROR"));
            assertTrue(replies.getAllValues().get(3).contains("ERROR"));
        } finally {
            socket.onClose();
        }
    }

    @Test
    void tokenCannotSetAnotherUsersPresence() throws Exception {
        UserPresenceService presence = mock(UserPresenceService.class);
        TeamChatWebSocket socket = socket(mock(MongoTemplate.class), presence);
        socket.onOpen(session(8L), "6203", "9");
        socket.onClose();
        verifyNoInteractions(presence);
    }

    private Session session(Long userId) throws Exception {
        Session session = mock(Session.class);
        when(session.getId()).thenReturn("connection-" + userId);
        when(session.getQueryString()).thenReturn("token=" + JwtUtils.generateToken(userId, "测试伙伴"));
        when(session.getBasicRemote()).thenReturn(mock(RemoteEndpoint.Basic.class));
        return session;
    }

    private TeamChatWebSocket socket(MongoTemplate mongo, UserPresenceService presence) {
        ContentSafetyService contentSafety = mock(ContentSafetyService.class);
        when(contentSafety.filter(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(contentSafety.filterGenerated(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        return new TeamChatWebSocket(mongo, mock(TeamAiTriggerPolicy.class), presence,
                mock(AccountSecurityService.class), mock(TeamCollaborationAccess.class), contentSafety);
    }

    @Test
    void normalizeAiMessageRemovesRepeatedAssistantPrefixes() {
        assertEquals("嗨！有什么我可以帮忙的吗？",
                TeamChatWebSocket.normalizeAiMessageContent("AI助手: AI助手: 嗨！有什么我可以帮忙的吗？"));
    }

    @Test
    void normalizeAiMessageRemovesDifferentAiNamePrefixes() {
        assertEquals("我可以帮你确认一下。",
                TeamChatWebSocket.normalizeAiMessageContent("AI小智：AI助手: 我可以帮你确认一下。"));
    }

    @Test
    void normalizeAiMessageKeepsRegularContent() {
        assertEquals("大家好，我是队伍聊天助手。",
                TeamChatWebSocket.normalizeAiMessageContent("大家好，我是队伍聊天助手。"));
    }
}

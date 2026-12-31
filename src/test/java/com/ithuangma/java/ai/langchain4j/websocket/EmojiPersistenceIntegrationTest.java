package com.ithuangma.java.ai.langchain4j.websocket;

import com.ithuangma.java.ai.langchain4j.Controller.ChatHistoryController;
import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.Story.ChatSession;
import com.ithuangma.java.ai.langchain4j.Story.MongoChatMemoryStory;
import com.ithuangma.java.ai.langchain4j.assistant.TeamChatAssistant;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import com.ithuangma.java.ai.langchain4j.util.SpringContextUtil;
import com.mongodb.client.MongoClients;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfSystemProperty(named = "phase2.integration", matches = "true")
class EmojiPersistenceIntegrationTest {
    @Test
    void appendingToLegacySessionsInitializesMissingAndNullArrays() {
        String database = "team_ai_qa_" + UUID.randomUUID().toString().replace("-", "");
        try (var client = MongoClients.create("mongodb://localhost:27017/?serverSelectionTimeoutMS=3000")) {
            MongoTemplate mongo = new MongoTemplate(client, database);
            try {
                mongo.getCollection("chat_sessions").insertMany(List.of(
                        new Document("_id", "6401"),
                        new Document("_id", "6402").append("messages", null).append("participants", null)));
                for (String teamId : List.of("6401", "6402")) {
                    Session session = mock(Session.class);
                    when(session.getId()).thenReturn(teamId);
                    when(session.getQueryString()).thenReturn("token=" + JwtUtils.generateToken(8L, "验收用户"));
                    when(session.getBasicRemote()).thenReturn(mock(RemoteEndpoint.Basic.class));
                    TeamChatWebSocket socket = socket(mongo, mock(TeamAiTriggerPolicy.class),
                            mock(UserPresenceService.class));
                    socket.onOpen(session, teamId, "8");
                    try {
                        socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"继续讨论😀\"}", session);
                        ChatSession stored = mongo.findById(teamId, ChatSession.class);
                        assertNotNull(stored);
                        assertNotNull(stored.getMessages());
                        assertEquals(List.of("继续讨论😀"), stored.getMessages().stream()
                                .map(com.ithuangma.java.ai.langchain4j.Story.ChatMessage::getContent).toList());
                        assertEquals(List.of("8"), stored.getParticipants());
                    } finally {
                        socket.onClose();
                    }
                }
            } finally {
                client.getDatabase(database).drop();
            }
        }
    }

    @Test
    void aiReplyAppendsWithoutOverwritingMessagesSentDuringGeneration() throws Exception {
        String database = "team_ai_qa_" + UUID.randomUUID().toString().replace("-", "");
        ApplicationContext original = (ApplicationContext) ReflectionTestUtils.getField(SpringContextUtil.class, "applicationContext");
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        try (var client = MongoClients.create("mongodb://localhost:27017/?serverSelectionTimeoutMS=3000")) {
            MongoTemplate mongo = new MongoTemplate(client, database);
            TeamChatAssistant assistant = mock(TeamChatAssistant.class);
            ApplicationContext context = mock(ApplicationContext.class);
            when(context.getBean(TeamChatAssistant.class)).thenReturn(assistant);
            ReflectionTestUtils.setField(SpringContextUtil.class, "applicationContext", context);
            when(assistant.generateTeamReply("6403", "8", "AI助手，安排计划😀"))
                    .thenAnswer(invocation -> {
                        started.countDown();
                        if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Test generation timed out");
                        return "周五一起讨论🎉";
                    });
            Session session = mock(Session.class);
            when(session.getId()).thenReturn("team-ai-integration-session");
            when(session.getQueryString()).thenReturn("token=" + JwtUtils.generateToken(8L, "验收用户"));
            RemoteEndpoint.Basic remote = mock(RemoteEndpoint.Basic.class);
            when(session.getBasicRemote()).thenReturn(remote);
            doAnswer(invocation -> {
                String event = invocation.getArgument(0);
                if (event.contains("AI_THINKING") && event.contains("false")) finished.countDown();
                return null;
            }).when(remote).sendText(anyString());
            TeamChatWebSocket socket = socket(mongo, new TeamAiTriggerPolicy(), mock(UserPresenceService.class));
            socket.onOpen(session, "6403", "8");
            try {
                socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"AI助手，安排计划😀\"}", session);
                assertTrue(started.await(5, TimeUnit.SECONDS));
                socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"我周五有空👍\"}", session);
                release.countDown();
                assertTrue(finished.await(5, TimeUnit.SECONDS));
                ChatSession stored = mongo.findById("6403", ChatSession.class);
                assertNotNull(stored);
                assertEquals(List.of("AI助手，安排计划😀", "我周五有空👍", "周五一起讨论🎉"),
                        stored.getMessages().stream().map(com.ithuangma.java.ai.langchain4j.Story.ChatMessage::getContent).toList());
                assertEquals(List.of("8"), stored.getParticipants());
                assertEquals("GROUP", stored.getType());
                assertEquals("6403", stored.getTeamId());
                MockMvcBuilders.standaloneSetup(historyController(mongo)).build()
                        .perform(get("/api/v1/chat-history/team/6403").requestAttr("userId", 8L))
                        .andExpect(jsonPath("$.code").value(200))
                        .andExpect(jsonPath("$.data[2].content").value("周五一起讨论🎉"))
                        .andExpect(jsonPath("$.data[2].senderType").value("AI"));
            } finally {
                release.countDown();
                if (started.getCount() == 0) finished.await(5, TimeUnit.SECONDS);
                socket.onClose();
                client.getDatabase(database).drop();
                ReflectionTestUtils.setField(SpringContextUtil.class, "applicationContext", original);
            }
        }
    }

    private ChatHistoryController historyController(MongoTemplate mongo) {
        ChatHistoryController controller = new ChatHistoryController();
        ReflectionTestUtils.setField(controller, "mongoTemplate", mongo);
        ReflectionTestUtils.setField(controller, "teamAccess", mock(TeamCollaborationAccess.class));
        return controller;
    }

    private TeamChatWebSocket socket(MongoTemplate mongo, TeamAiTriggerPolicy triggerPolicy, UserPresenceService presence) {
        ContentSafetyService contentSafety = mock(ContentSafetyService.class);
        when(contentSafety.filter(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(contentSafety.filterGenerated(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        return new TeamChatWebSocket(mongo, triggerPolicy, presence, mock(AccountSecurityService.class),
                mock(TeamCollaborationAccess.class), contentSafety);
    }

    @Test
    void teamAndAiEmojiSurviveRealMongoRoundTrip() throws Exception {
        String database = "phase2_qa_" + UUID.randomUUID().toString().replace("-", "");
        try (var client = MongoClients.create("mongodb://localhost:27017/?serverSelectionTimeoutMS=3000")) {
            MongoTemplate mongo = new MongoTemplate(client, database);
            try {
                UserPresenceService presence = mock(UserPresenceService.class);
                TeamChatWebSocket socket = socket(mongo, mock(TeamAiTriggerPolicy.class), presence);
                Session session = mock(Session.class);
                when(session.getId()).thenReturn("phase2-integration");
                when(session.getQueryString()).thenReturn("token=" + JwtUtils.generateToken(8L, "验收用户"));
                when(session.getBasicRemote()).thenReturn(mock(RemoteEndpoint.Basic.class));
                socket.onOpen(session, "6404", "8");
                try {
                    socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"一起学习😀🎉❤️\"}", session);
                    socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"👍👍👍\"}", session);
                } finally {
                    socket.onClose();
                }
                ChatSession stored = mongo.findById("6404", ChatSession.class);
                assertNotNull(stored);
                assertEquals(List.of("一起学习😀🎉❤️", "👍👍👍"),
                        stored.getMessages().stream().map(com.ithuangma.java.ai.langchain4j.Story.ChatMessage::getContent).toList());
                MockMvcBuilders.standaloneSetup(historyController(mongo)).build()
                        .perform(get("/api/v1/chat-history/team/6404").requestAttr("userId", 8L))
                        .andExpect(jsonPath("$.code").value(200))
                        .andExpect(jsonPath("$.data[0].content").value("一起学习😀🎉❤️"))
                        .andExpect(jsonPath("$.data[1].content").value("👍👍👍"));
                MongoChatMemoryStory memory = new MongoChatMemoryStory();
                ReflectionTestUtils.setField(memory, "mongoTemplate", mongo);
                memory.updateMessages("phase2-ai-emoji", List.of(UserMessage.from("你好😀❤️"), AiMessage.from("一起加油💪🎉")));
                var restored = memory.getMessages("phase2-ai-emoji");
                assertEquals("你好😀❤️", ((UserMessage) restored.get(0)).singleText());
                assertEquals("一起加油💪🎉", ((AiMessage) restored.get(1)).text());
            } finally {
                client.getDatabase(database).drop();
            }
        }
    }
}

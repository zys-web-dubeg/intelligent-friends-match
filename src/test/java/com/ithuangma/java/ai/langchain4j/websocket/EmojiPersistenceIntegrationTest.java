package com.ithuangma.java.ai.langchain4j.websocket;

import com.ithuangma.java.ai.langchain4j.Controller.ChatHistoryController;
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
                        new Document("_id", "legacy-missing"),
                        new Document("_id", "legacy-null").append("messages", null).append("participants", null)));
                for (String teamId : List.of("legacy-missing", "legacy-null")) {
                    Session session = mock(Session.class);
                    when(session.getId()).thenReturn(teamId);
                    when(session.getQueryString()).thenReturn("token=" + JwtUtils.generateToken(8L, "验收用户"));
                    when(session.getBasicRemote()).thenReturn(mock(RemoteEndpoint.Basic.class));
                    TeamChatWebSocket socket = new TeamChatWebSocket(mongo, mock(TeamAiTriggerPolicy.class),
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
            when(assistant.generateTeamReply("team-ai-integration", "8", "AI助手，安排计划😀"))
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
            TeamChatWebSocket socket = new TeamChatWebSocket(mongo, new TeamAiTriggerPolicy(), mock(UserPresenceService.class));
            socket.onOpen(session, "team-ai-integration", "8");
            try {
                socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"AI助手，安排计划😀\"}", session);
                assertTrue(started.await(5, TimeUnit.SECONDS));
                socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"我周五有空👍\"}", session);
                release.countDown();
                assertTrue(finished.await(5, TimeUnit.SECONDS));
                ChatSession stored = mongo.findById("team-ai-integration", ChatSession.class);
                assertNotNull(stored);
                assertEquals(List.of("AI助手，安排计划😀", "我周五有空👍", "周五一起讨论🎉"),
                        stored.getMessages().stream().map(com.ithuangma.java.ai.langchain4j.Story.ChatMessage::getContent).toList());
                assertEquals(List.of("8"), stored.getParticipants());
                assertEquals("GROUP", stored.getType());
                assertEquals("team-ai-integration", stored.getTeamId());
                MockMvcBuilders.standaloneSetup(historyController(mongo)).build()
                        .perform(get("/api/v1/chat-history/team/team-ai-integration"))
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
        return controller;
    }

    @Test
    void teamAndAiEmojiSurviveRealMongoRoundTrip() throws Exception {
        String database = "phase2_qa_" + UUID.randomUUID().toString().replace("-", "");
        try (var client = MongoClients.create("mongodb://localhost:27017/?serverSelectionTimeoutMS=3000")) {
            MongoTemplate mongo = new MongoTemplate(client, database);
            try {
                UserPresenceService presence = mock(UserPresenceService.class);
                TeamChatWebSocket socket = new TeamChatWebSocket(mongo, mock(TeamAiTriggerPolicy.class), presence);
                Session session = mock(Session.class);
                when(session.getId()).thenReturn("phase2-integration");
                when(session.getQueryString()).thenReturn("token=" + JwtUtils.generateToken(8L, "验收用户"));
                when(session.getBasicRemote()).thenReturn(mock(RemoteEndpoint.Basic.class));
                socket.onOpen(session, "phase2-emoji-team", "8");
                try {
                    socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"一起学习😀🎉❤️\"}", session);
                    socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"👍👍👍\"}", session);
                } finally {
                    socket.onClose();
                }
                ChatSession stored = mongo.findById("phase2-emoji-team", ChatSession.class);
                assertNotNull(stored);
                assertEquals(List.of("一起学习😀🎉❤️", "👍👍👍"),
                        stored.getMessages().stream().map(com.ithuangma.java.ai.langchain4j.Story.ChatMessage::getContent).toList());
                ChatHistoryController controller = new ChatHistoryController();
                ReflectionTestUtils.setField(controller, "mongoTemplate", mongo);
                MockMvcBuilders.standaloneSetup(controller).build()
                        .perform(get("/api/v1/chat-history/team/phase2-emoji-team"))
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

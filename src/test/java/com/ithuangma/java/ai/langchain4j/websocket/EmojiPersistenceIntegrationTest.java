package com.ithuangma.java.ai.langchain4j.websocket;

import com.ithuangma.java.ai.langchain4j.Controller.ChatHistoryController;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.Story.ChatSession;
import com.ithuangma.java.ai.langchain4j.Story.MongoChatMemoryStory;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import com.mongodb.client.MongoClients;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfSystemProperty(named = "phase2.integration", matches = "true")
class EmojiPersistenceIntegrationTest {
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

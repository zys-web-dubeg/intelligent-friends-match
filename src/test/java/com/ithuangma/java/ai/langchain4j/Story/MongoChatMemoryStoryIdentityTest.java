package com.ithuangma.java.ai.langchain4j.Story;

import dev.langchain4j.data.message.UserMessage;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class MongoChatMemoryStoryIdentityTest {
    private final MongoTemplate mongoTemplate = mock(MongoTemplate.class);
    private final MongoChatMemoryStory story = new MongoChatMemoryStory();

    @BeforeEach
    void setUp() {
        RequestContextHolder.resetRequestAttributes();
        ReflectionTestUtils.setField(story, "mongoTemplate", mongoTemplate);
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @ParameterizedTest
    @CsvSource({
            "learning, learning",
            "love, tuzhixing",
            "shopping, yangnan",
            "xiaozhi, zhangzhikang",
            "partner, partner_matching"
    })
    void derivesPrivateMetadataWithoutHttpContext(String prefix, String assistantId) {
        Document fields = updateAndCapture(prefix + ":8:0");

        assertEquals("8", fields.get("userId"));
        assertEquals(assistantId, fields.get("aiId"));
        assertEquals("PRIVATE", fields.get("type"));
    }

    @ParameterizedTest
    @CsvSource({
            "learning, learning",
            "love, tuzhixing",
            "shopping, yangnan",
            "xiaozhi, zhangzhikang",
            "partner, partner_matching"
    })
    void requestCannotOverrideNamespacedIdentity(String prefix, String assistantId) {
        String requestUri = "learning".equals(prefix) ? "/api/love/chat" : "/api/learning/chat";
        MockHttpServletRequest request = new MockHttpServletRequest("POST", requestUri);
        request.setAttribute("userId", 999L);
        request.setAttribute("aiId", "untrusted");
        request.setAttribute("type", "GROUP");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        Document fields = updateAndCapture(prefix + ":8:15");

        assertEquals("8", fields.get("userId"));
        assertEquals(assistantId, fields.get("aiId"));
        assertEquals("PRIVATE", fields.get("type"));
    }

    @Test
    void acceptsMaximumLongUserAndConversationIds() {
        Document fields = updateAndCapture("partner:" + Long.MAX_VALUE + ":" + Long.MAX_VALUE);

        assertEquals(Long.toString(Long.MAX_VALUE), fields.get("userId"));
        assertEquals("partner_matching", fields.get("aiId"));
        assertEquals("PRIVATE", fields.get("type"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "learning:0:1",
            "love:-1:1",
            "shopping:1:-1",
            "xiaozhi:01:1",
            "partner:1:01",
            "learning:+1:1",
            "love:1:+1",
            "shopping:9223372036854775808:1",
            "xiaozhi:1:9223372036854775808",
            "partner:10000000000000000000:1",
            "learning:1:10000000000000000000",
            "love:１:1",
            "shopping:1:１",
            "xiaozhi:1:",
            "partner::1",
            "learning:1",
            "love:1:1:2",
            "shopping:1:1suffix",
            "xiaozhi:1:1\n",
            " partner:1:1",
            "learning:1:1 ",
            "Learning:1:1",
            "unknown:1:1"
    })
    void doesNotDeriveIdentityFromMalformedMemoryId(String memoryId) {
        Document fields = updateAndCapture(memoryId);

        assertFalse(fields.containsKey("userId"));
        assertFalse(fields.containsKey("aiId"));
        assertFalse(fields.containsKey("type"));
    }

    @ParameterizedTest
    @CsvSource({
            "/api/learning/chat, learning",
            "/api/love/chat, tuzhixing",
            "/api/shopping/chat, yangnan",
            "/api/xiaozhi/chat, zhangzhikang"
    })
    void legacyMemoryRetainsRequestMetadataFallback(String requestUri, String assistantId) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", requestUri);
        request.setAttribute("userId", 8L);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        Document fields = updateAndCapture(42L);

        assertEquals("8", fields.get("userId"));
        assertEquals(assistantId, fields.get("aiId"));
        assertFalse(fields.containsKey("type"));
    }

    @Test
    void legacyMemoryWithoutRequestRetainsExistingMetadata() {
        Document fields = updateAndCapture(42L);

        assertFalse(fields.containsKey("userId"));
        assertFalse(fields.containsKey("aiId"));
        assertFalse(fields.containsKey("type"));
    }

    private Document updateAndCapture(Object memoryId) {
        story.updateMessages(memoryId, List.of(UserMessage.from("hello")));

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).upsert(query.capture(), update.capture(), eq(ChatSession.class));
        assertEquals(memoryId.toString(), query.getValue().getQueryObject().get("sessionId"));
        Document fields = update.getValue().getUpdateObject().get("$set", Document.class);
        assertEquals(memoryId.toString(), fields.get("sessionId"));
        assertEquals(1, fields.getList("messages", ChatMessage.class).size());
        return fields;
    }
}

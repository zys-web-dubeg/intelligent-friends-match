package com.ithuangma.java.ai.langchain4j.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.Story.ChatMessage;
import com.ithuangma.java.ai.langchain4j.Story.ChatSession;
import com.ithuangma.java.ai.langchain4j.assistant.TeamChatAssistant;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import com.ithuangma.java.ai.langchain4j.util.SpringContextUtil;
import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationContext;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TeamChatWebSocketAiTest {
    private static final String TEAM = "6301";
    private final ObjectMapper mapper = new ObjectMapper();
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final TeamChatAssistant assistant = mock(TeamChatAssistant.class);
    private final AccountSecurityService accounts = mock(AccountSecurityService.class);
    private final TeamCollaborationAccess access = mock(TeamCollaborationAccess.class);
    private final ContentSafetyService contentSafety = mock(ContentSafetyService.class);
    private final List<Client> clients = new ArrayList<>();
    private ApplicationContext originalContext;

    @BeforeEach
    void setUp() {
        when(contentSafety.filter(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(contentSafety.filterGenerated(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        originalContext = (ApplicationContext) ReflectionTestUtils.getField(SpringContextUtil.class, "applicationContext");
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(TeamChatAssistant.class)).thenReturn(assistant);
        ReflectionTestUtils.setField(SpringContextUtil.class, "applicationContext", context);
        when(mongo.findById(TEAM, ChatSession.class, "chat_sessions")).thenReturn(ChatSession.builder()
                .messages(new ArrayList<>()).participants(new ArrayList<>()).build());
    }

    @AfterEach
    void tearDown() {
        clients.forEach(client -> client.socket.onMessage("{\"type\":\"AI_CONVERSATION_END\"}", client.session));
        clients.forEach(client -> client.socket.onClose());
        ReflectionTestUtils.setField(SpringContextUtil.class, "applicationContext", originalContext);
    }

    @Test
    void directAssistantCallBroadcastsThinkingAndOneReplyWithTheActualRequester() throws Exception {
        Client sender = client(8L);
        Client member = client(9L);
        when(assistant.generateTeamReply(TEAM, "8", "AI助手帮我安排计划")).thenReturn("AI助手: 先确认时间😀");

        sender.send("MESSAGE", "AI助手帮我安排计划");

        assertTrue(sender.finished.await(5, TimeUnit.SECONDS), "AI must finish its visible thinking state");
        verify(assistant).generateTeamReply(TEAM, "8", "AI助手帮我安排计划");
        assertEquals(List.of("MESSAGE", "AI_THINKING", "AI_MESSAGE", "AI_THINKING"), sender.types());
        assertEquals(sender.events, member.events);
        assertTrue(sender.events.get(1).path("thinking").asBoolean());
        assertFalse(sender.events.get(3).path("thinking").asBoolean());
        assertEquals("先确认时间😀", sender.events.get(2).path("content").asText());
        assertEquals(List.of("HUMAN", "AI"), appendedMessages().stream().map(ChatMessage::getSenderType).toList());
        verify(mongo, never()).save(any(), anyString());
    }

    @Test
    void explicitTriggerAlsoPersistsAndBroadcastsTheHumanRequestOnce() throws Exception {
        Client sender = client(8L);
        when(assistant.generateTeamReply(TEAM, "8", "总结讨论")).thenReturn("讨论如下");

        sender.send("AI_TRIGGER", "总结讨论");

        assertTrue(sender.finished.await(5, TimeUnit.SECONDS));
        verify(assistant).generateTeamReply(TEAM, "8", "总结讨论");
        assertEquals(1, sender.types().stream().filter("MESSAGE"::equals).count());
        assertEquals(List.of("总结讨论", "讨论如下"), appendedMessages().stream().map(ChatMessage::getContent).toList());
    }

    @Test
    void ordinaryChatNeverStartsAnAiRequest() throws Exception {
        Client sender = client(8L);

        sender.send("MESSAGE", "大家给点建议");

        verifyNoInteractions(assistant);
        assertEquals(List.of("MESSAGE"), sender.types());
        assertEquals(1, appendedMessages().size());
    }

    @Test
    void wakeUpKeepsFollowingMessagesInTheConversationWithoutRepeatingPrefixes() throws Exception {
        Client sender = client(8L);
        when(assistant.generateTeamReply(anyString(), anyString(), anyString())).thenReturn("继续讨论");

        for (String content : List.of("@AI 安排计划", "可以详细一些吗", "那周五如何分工😀")) {
            sender.finished = new CountDownLatch(1);
            sender.send("MESSAGE", content);
            assertTrue(sender.finished.await(5, TimeUnit.SECONDS), "Each follow-up must receive a reply");
            verify(assistant).generateTeamReply(TEAM, "8", content);
        }

        assertEquals(List.of(false, true), sender.conversationStates());
        assertEquals(3, sender.types().stream().filter("AI_MESSAGE"::equals).count());
        assertEquals(6, appendedMessages().size());
    }

    @Test
    void assistantButtonStartsAConversationWithoutPublishingAChatMessage() throws Exception {
        Client sender = client(8L);
        assertEquals(List.of(false), sender.conversationStates());

        sender.control("AI_CONVERSATION_START");

        assertEquals(List.of(false, true), sender.conversationStates());
        verifyNoInteractions(mongo, assistant);
        when(assistant.generateTeamReply(TEAM, "8", "帮我安排计划")).thenReturn("先确认时间");
        sender.send("MESSAGE", "帮我安排计划");
        assertTrue(sender.finished.await(5, TimeUnit.SECONDS));
        verify(assistant).generateTeamReply(TEAM, "8", "帮我安排计划");
    }

    @Test
    void endingConversationStopsAutomaticRepliesAndAllowsWakeUpAgain() throws Exception {
        Client sender = client(8L);
        when(assistant.generateTeamReply(anyString(), anyString(), anyString())).thenReturn("好的");
        sender.send("AI_TRIGGER", "总结讨论");
        assertTrue(sender.finished.await(5, TimeUnit.SECONDS));

        sender.control("AI_CONVERSATION_END");
        sender.send("MESSAGE", "大家周五见");

        verify(assistant, times(1)).generateTeamReply(anyString(), anyString(), anyString());
        assertEquals(List.of(false, true, false), sender.conversationStates());
        sender.finished = new CountDownLatch(1);
        sender.send("MESSAGE", "AI助手，再帮我检查一下");
        assertTrue(sender.finished.await(5, TimeUnit.SECONDS));
        assertEquals(List.of(false, true, false, true), sender.conversationStates());
        assertEquals(List.of("总结讨论", "好的", "大家周五见", "AI助手，再帮我检查一下", "好的"),
                appendedMessages().stream().map(ChatMessage::getContent).toList());
    }

    @Test
    void activeConversationSurvivesDisconnectAndIsRestoredOnReconnect() throws Exception {
        Client sender = client(8L);
        when(assistant.generateTeamReply(anyString(), anyString(), anyString())).thenReturn("继续讨论");
        sender.send("MESSAGE", "@AI 安排计划");
        assertTrue(sender.finished.await(5, TimeUnit.SECONDS));
        sender.socket.onClose();

        Client reconnected = client(8L);

        assertEquals(List.of(true), reconnected.conversationStates());
        reconnected.send("MESSAGE", "刚才的计划再详细一些");
        assertTrue(reconnected.finished.await(5, TimeUnit.SECONDS));
        verify(assistant).generateTeamReply(TEAM, "8", "刚才的计划再详细一些");
    }

    @Test
    void activeConversationDoesNotStartAiForOtherMembersOrOtherTeams() throws Exception {
        Client sender = client(8L);
        Client member = client(9L);
        Client otherTeam = client("6302", 8L);
        when(assistant.generateTeamReply(anyString(), anyString(), anyString())).thenReturn("好的");
        sender.send("MESSAGE", "@AI 安排计划");
        assertTrue(sender.finished.await(5, TimeUnit.SECONDS));

        member.send("MESSAGE", "我周五有空");
        otherTeam.send("MESSAGE", "这里继续讨论");

        assertEquals(List.of(false), member.conversationStates());
        assertEquals(List.of(false), otherTeam.conversationStates());
        verify(assistant).generateTeamReply(TEAM, "8", "@AI 安排计划");
        verifyNoMoreInteractions(assistant);
    }

    @Test
    void conversationChangesAreSynchronizedAcrossOnlyTheSameMembersConnections() throws Exception {
        Client sender = client(8L);
        Client sameMember = client(8L);
        Client otherMember = client(9L);

        sender.control("AI_CONVERSATION_START");
        assertEquals(List.of(false, true), sender.conversationStates());
        assertEquals(sender.conversationStates(), sameMember.conversationStates());
        assertEquals(List.of(false), otherMember.conversationStates());
        sameMember.control("AI_CONVERSATION_END");
        sender.send("MESSAGE", "回到普通群聊");

        assertEquals(List.of(false, true, false), sender.conversationStates());
        assertEquals(sender.conversationStates(), sameMember.conversationStates());
        verifyNoInteractions(assistant);
        assertEquals(1, appendedMessages().size());
    }

    @Test
    void endingDuringGenerationKeepsTheCurrentReplyAndStopsLaterAutomaticReplies() throws Exception {
        Client sender = client(8L);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(assistant.generateTeamReply(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
            started.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Test did not release generation");
            return "本次回复仍然送达";
        });
        try {
            sender.send("MESSAGE", "@AI 安排计划");
            assertTrue(started.await(5, TimeUnit.SECONDS));
            sender.control("AI_CONVERSATION_END");
        } finally {
            release.countDown();
            assertTrue(sender.finished.await(5, TimeUnit.SECONDS));
        }
        sender.send("MESSAGE", "大家继续讨论");

        assertEquals(List.of(false, true, false), sender.conversationStates());
        assertEquals(1, sender.types().stream().filter("AI_MESSAGE"::equals).count());
        verify(assistant).generateTeamReply(TEAM, "8", "@AI 安排计划");
        verifyNoMoreInteractions(assistant);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "AI助手: "})
    void emptyRepliesStopThinkingAndShowAnActionableError(String reply) throws Exception {
        Client sender = client(8L);
        when(assistant.generateTeamReply(anyString(), anyString(), anyString())).thenReturn(reply);

        sender.send("MESSAGE", "@AI 你好");

        assertTrue(sender.finished.await(5, TimeUnit.SECONDS));
        assertEquals(List.of("MESSAGE", "AI_THINKING", "ERROR", "AI_THINKING"), sender.types());
        assertEquals("AI_REPLY_FAILED", sender.events.get(2).path("code").asText());
        assertTrue(sender.events.get(2).path("message").asText().contains("重试"));
        assertEquals(1, appendedMessages().size());
    }

    @Test
    void modelFailureIsVisibleAndDoesNotPreventTheNextRequest() throws Exception {
        Client sender = client(8L);
        when(assistant.generateTeamReply(anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("private-provider-detail")).thenReturn("这次成功了");

        sender.send("MESSAGE", "@AI 你好");
        assertTrue(sender.finished.await(5, TimeUnit.SECONDS));
        assertEquals("AI_REPLY_FAILED", sender.events.get(2).path("code").asText());
        assertFalse(sender.events.get(2).toString().contains("private-provider-detail"));
        sender.finished = new CountDownLatch(1);
        sender.send("MESSAGE", "再试一次");

        assertTrue(sender.finished.await(5, TimeUnit.SECONDS));
        verify(assistant, times(2)).generateTeamReply(eq(TEAM), eq("8"), anyString());
        assertEquals(1, sender.types().stream().filter("AI_MESSAGE"::equals).count());
    }

    @Test
    void concurrentCallsTellTheRequesterTheAssistantIsBusyAndKeepNormalMessages() throws Exception {
        Client sender = client(8L);
        Client member = client(9L);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(assistant.generateTeamReply(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
            started.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Test did not release generation");
            return "第一条请求的回复";
        });
        try {
            sender.send("MESSAGE", "@AI 安排计划");
            assertTrue(started.await(5, TimeUnit.SECONDS));
            member.send("MESSAGE", "@AI 总结讨论");
            member.send("MESSAGE", "我周五有空");
            assertTrue(member.events.stream().anyMatch(event -> "AI_BUSY".equals(event.path("code").asText())));
            assertFalse(sender.events.stream().anyMatch(event -> "AI_BUSY".equals(event.path("code").asText())));
        } finally {
            release.countDown();
            assertTrue(sender.finished.await(5, TimeUnit.SECONDS));
        }
        verify(assistant).generateTeamReply(TEAM, "8", "@AI 安排计划");
        verifyNoMoreInteractions(assistant);
        assertEquals(List.of("@AI 安排计划", "@AI 总结讨论", "我周五有空", "第一条请求的回复"),
                appendedMessages().stream().map(ChatMessage::getContent).toList());
        verify(mongo, never()).save(any(), anyString());
    }

    private List<ChatMessage> appendedMessages() {
        ArgumentCaptor<Update> updates = ArgumentCaptor.forClass(Update.class);
        verify(mongo, atLeastOnce()).upsert(any(Query.class), updates.capture(), eq(ChatSession.class), eq("chat_sessions"));
        return updates.getAllValues().stream()
                .map(update -> (ChatMessage) update.getUpdateObject().get("$push", org.bson.Document.class).get("messages"))
                .toList();
    }

    private Client client(Long userId) throws Exception {
        return client(TEAM, userId);
    }

    private Client client(String teamId, Long userId) throws Exception {
        Client client = new Client();
        client.session = mock(Session.class);
        when(client.session.getId()).thenReturn("ai-client-" + userId);
        when(client.session.getQueryString()).thenReturn("token=" + JwtUtils.generateToken(userId, "测试伙伴"));
        RemoteEndpoint.Basic remote = mock(RemoteEndpoint.Basic.class);
        when(client.session.getBasicRemote()).thenReturn(remote);
        doAnswer(invocation -> {
            JsonNode event = mapper.readTree((String) invocation.getArgument(0));
            if ("AI_CONVERSATION".equals(event.path("type").asText())) client.conversationEvents.add(event);
            else if (!"CONNECT".equals(event.path("type").asText())) client.events.add(event);
            if ("AI_THINKING".equals(event.path("type").asText()) && !event.path("thinking").asBoolean()) {
                client.finished.countDown();
            }
            return null;
        }).when(remote).sendText(anyString());
        client.socket = new TeamChatWebSocket(mongo, new TeamAiTriggerPolicy(), mock(UserPresenceService.class),
                accounts, access, contentSafety);
        clients.add(client);
        client.socket.onOpen(client.session, teamId, String.valueOf(userId));
        return client;
    }

    private class Client {
        private final List<JsonNode> events = new CopyOnWriteArrayList<>();
        private final List<JsonNode> conversationEvents = new CopyOnWriteArrayList<>();
        private CountDownLatch finished = new CountDownLatch(1);
        private Session session;
        private TeamChatWebSocket socket;

        private void send(String type, String content) throws Exception {
            socket.onMessage(mapper.writeValueAsString(java.util.Map.of("type", type, "content", content)), session);
        }

        private void control(String type) throws Exception {
            socket.onMessage(mapper.writeValueAsString(Map.of("type", type)), session);
        }

        private List<Boolean> conversationStates() {
            return conversationEvents.stream().map(event -> event.path("active").asBoolean()).toList();
        }

        private List<String> types() {
            return events.stream().map(event -> event.path("type").asText()).toList();
        }
    }
}

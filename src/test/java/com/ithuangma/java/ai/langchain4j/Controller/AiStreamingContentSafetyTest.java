package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.ChatForm;
import com.ithuangma.java.ai.langchain4j.Config.ContentSafetyProperties;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.StatisticsService;
import com.ithuangma.java.ai.langchain4j.assistant.LearningAgent;
import com.ithuangma.java.ai.langchain4j.assistant.LoveAgent;
import com.ithuangma.java.ai.langchain4j.assistant.PartnerMatchingAgent;
import com.ithuangma.java.ai.langchain4j.assistant.ShoppingAgent;
import com.ithuangma.java.ai.langchain4j.assistant.XiaozhiAgent;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.RequestAttribute;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiStreamingContentSafetyTest {
    private ContentSafetyService safety;

    @BeforeEach
    void setUp() {
        ContentSafetyProperties properties = new ContentSafetyProperties();
        properties.setSensitiveWords(List.of("笨蛋"));
        properties.setHighRiskWords(List.of("高风险词"));
        safety = new ContentSafetyService(properties);
    }

    @ParameterizedTest
    @ValueSource(strings = {"learning", "love", "shopping", "xiaozhi"})
    void genericHttpEntriesFilterInputAndCheckWordsAcrossOutputFragments(String name) {
        Entry entry = entry(name, Flux.just("这是笨", "蛋"));
        ChatForm form = form("不要说笨蛋");

        List<String> result = entry.chat().apply(form, 8L).collectList().block(Duration.ofSeconds(1));

        assertEquals(List.of("这是**"), result);
        verifyAgentInput(entry, name + ":8:7", "不要说**");
        assertEquals("不要说笨蛋", form.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"learning", "love", "shopping", "xiaozhi"})
    void genericHttpEntriesRejectInputBeforeCallingAgentOrRecordingStatistics(String name) {
        Entry entry = entry(name, Flux.just("不应调用"));

        BusinessException failure = assertThrows(BusinessException.class,
                () -> entry.chat().apply(form("高\u200B风险词"), 8L));

        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), failure.getCode());
        assertEquals("内容包含不适宜的信息，请调整后重试。", failure.getMessage());
        verifyNoInteractions(entry.agent(), entry.statistics());
    }

    @ParameterizedTest
    @ValueSource(strings = {"learning", "love", "shopping", "xiaozhi"})
    void genericHttpEntriesReplaceUnsafeGeneratedReplies(String name) {
        Entry entry = entry(name, Flux.just("高风", "险词"));

        assertEquals(List.of(ContentSafetyService.GENERATED_FALLBACK), entry.chat().apply(form("你好"), 8L)
                .collectList().block(Duration.ofSeconds(1)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"learning", "love", "shopping", "xiaozhi"})
    void genericHttpEntriesBindMemoryToAuthenticatedUserAssistantAndConversation(String name) throws Exception {
        Entry entry = entry(name, Flux.just("安全回复"));
        ChatForm request = form("你好");
        request.setUserId(777L);

        entry.chat().apply(request, 8L).collectList().block(Duration.ofSeconds(1));
        entry.chat().apply(request, 9L).collectList().block(Duration.ofSeconds(1));
        request.setMemoryId(0L);
        entry.chat().apply(request, 8L).collectList().block(Duration.ofSeconds(1));

        verifyAgentInput(entry, name + ":8:7", "你好");
        verifyAgentInput(entry, name + ":9:7", "你好");
        verifyAgentInput(entry, name + ":8:0", "你好");
        RequestAttribute identity = entry.controller().getClass().getMethod("chat", ChatForm.class, Long.class)
                .getParameters()[1].getAnnotation(RequestAttribute.class);
        assertNotNull(identity);
        assertEquals("userId", identity.value());
        assertTrue(identity.required());
        assertEquals(777L, request.getUserId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"learning", "love", "shopping", "xiaozhi"})
    void genericHttpEntriesRejectMissingOrInvalidAuthenticationBeforeAnyAgentWork(String name) {
        Entry entry = entry(name, Flux.just("不应调用"));

        for (Long userId : java.util.Arrays.asList(null, 0L, -1L)) {
            BusinessException failure = assertThrows(BusinessException.class,
                    () -> entry.chat().apply(form("你好"), userId));
            assertEquals(ErrorCode.NOT_LOGIN.getCode(), failure.getCode());
            assertEquals("请先登录后再使用AI助手", failure.getMessage());
        }

        verifyNoInteractions(entry.agent(), entry.statistics());
    }

    @ParameterizedTest
    @ValueSource(strings = {"learning", "love", "shopping", "xiaozhi"})
    void genericHttpEntriesRejectInvalidConversationsBeforeAnyAgentWork(String name) {
        Entry entry = entry(name, Flux.just("不应调用"));

        for (Long memoryId : java.util.Arrays.asList(null, -1L)) {
            ChatForm request = form("你好");
            request.setMemoryId(memoryId);
            BusinessException failure = assertThrows(BusinessException.class,
                    () -> entry.chat().apply(request, 8L));
            assertEquals(ErrorCode.PARAMS_ERROR.getCode(), failure.getCode());
            assertEquals("会话ID无效，请重新开始对话", failure.getMessage());
        }

        verifyNoInteractions(entry.agent(), entry.statistics());
    }

    @ParameterizedTest
    @ValueSource(strings = {"learning", "love", "shopping", "xiaozhi"})
    void genericHttpEntriesRejectEmptyAndOverlongMessagesUsingCodePoints(String name) {
        Entry entry = entry(name, Flux.just("不应调用"));

        assertThrows(BusinessException.class, () -> entry.chat().apply(null, 8L));
        for (String message : java.util.Arrays.asList(null, "", " \t\n", "字".repeat(2001), "😀".repeat(2001))) {
            BusinessException failure = assertThrows(BusinessException.class,
                    () -> entry.chat().apply(form(message), 8L));
            assertEquals(ErrorCode.PARAMS_ERROR.getCode(), failure.getCode());
            assertEquals("请输入1到2000个字符的消息", failure.getMessage());
        }

        verifyNoInteractions(entry.agent(), entry.statistics());
    }

    @ParameterizedTest
    @ValueSource(strings = {"learning", "love", "shopping", "xiaozhi"})
    void genericHttpEntriesAcceptOneOrTwoThousandSupplementaryCodePoints(String name) {
        Entry entry = entry(name, Flux.just("安全回复"));

        for (String message : List.of("😀", "😀".repeat(2000))) {
            assertEquals(List.of("安全回复"), entry.chat().apply(form(message), 8L)
                    .collectList().block(Duration.ofSeconds(1)));
            verifyAgentInput(entry, name + ":8:7", message);
        }
    }

    @Test
    void partnerSseKeepsMessageAndDoneEventsWithAuthenticatedMemoryIdentity() {
        PartnerMatchingAgent agent = mock(PartnerMatchingAgent.class);
        PartnerMatchingController controller = partnerController(agent);
        when(agent.chat("partner:8:7", "[当前登录用户ID: 8] 不要说**"))
                .thenReturn(Flux.just("高风", "险词"));

        List<ServerSentEvent<Map<String, String>>> result = controller.chatWithAssistant(form("不要说笨蛋"), 8L)
                .collectList().block(Duration.ofSeconds(1));

        assertNotNull(result);
        assertEquals(2, result.size());
        assertEquals("message", result.get(0).event());
        assertEquals(Map.of("content", ContentSafetyService.GENERATED_FALLBACK), result.get(0).data());
        assertEquals("done", result.get(1).event());
        verify(agent).chat("partner:8:7", "[当前登录用户ID: 8] 不要说**");
    }

    @Test
    void partnerSseRejectsHighRiskInputBeforeCallingTheAgent() {
        PartnerMatchingAgent agent = mock(PartnerMatchingAgent.class);
        PartnerMatchingController controller = partnerController(agent);

        assertThrows(BusinessException.class, () -> controller.chatWithAssistant(form("高风险词"), 8L));

        verifyNoInteractions(agent);
    }

    @Test
    void partnerSseProviderFailureEmitsOnlyTheExistingFriendlyErrorEvent() {
        PartnerMatchingAgent agent = mock(PartnerMatchingAgent.class);
        PartnerMatchingController controller = partnerController(agent);
        when(agent.chat("partner:8:7", "[当前登录用户ID: 8] 你好"))
                .thenReturn(Flux.concat(Flux.just("未经审核的片段"),
                        Flux.error(new IllegalStateException("private-provider private-token"))));

        List<ServerSentEvent<Map<String, String>>> result = controller.chatWithAssistant(form("你好"), 8L)
                .collectList().block(Duration.ofSeconds(1));

        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("error", result.get(0).event());
        assertEquals(Map.of("content", "AI匹配服务暂时不可用，请稍后重试"), result.get(0).data());
    }

    private Entry entry(String name, Flux<String> output) {
        Object controller;
        Object agent;
        BiFunction<ChatForm, Long, Flux<String>> chat;
        switch (name) {
            case "learning" -> {
                LearningController learning = new LearningController();
                LearningAgent model = mock(LearningAgent.class);
                lenient().when(model.chat(anyString(), anyString())).thenReturn(output);
                ReflectionTestUtils.setField(learning, "learningAgent", model);
                controller = learning;
                agent = model;
                chat = learning::chat;
            }
            case "love" -> {
                LoveController love = new LoveController();
                LoveAgent model = mock(LoveAgent.class);
                lenient().when(model.chat(anyString(), anyString())).thenReturn(output);
                ReflectionTestUtils.setField(love, "loveAgent", model);
                controller = love;
                agent = model;
                chat = love::chat;
            }
            case "shopping" -> {
                ShoppingController shopping = new ShoppingController();
                ShoppingAgent model = mock(ShoppingAgent.class);
                lenient().when(model.chat(anyString(), anyString())).thenReturn(output);
                ReflectionTestUtils.setField(shopping, "shoppingAgent", model);
                controller = shopping;
                agent = model;
                chat = shopping::chat;
            }
            case "xiaozhi" -> {
                XiaozhiController xiaozhi = new XiaozhiController();
                XiaozhiAgent model = mock(XiaozhiAgent.class);
                lenient().when(model.chat(anyString(), anyString())).thenReturn(output);
                ReflectionTestUtils.setField(xiaozhi, "xiaozhiAgent", model);
                controller = xiaozhi;
                agent = model;
                chat = xiaozhi::chat;
            }
            default -> throw new IllegalArgumentException(name);
        }
        StatisticsService statistics = mock(StatisticsService.class);
        ReflectionTestUtils.setField(controller, "contentSafetyService", safety);
        ReflectionTestUtils.setField(controller, "statisticsService", statistics);
        return new Entry(controller, agent, statistics, chat);
    }

    private void verifyAgentInput(Entry entry, String memoryId, String message) {
        if (entry.agent() instanceof LearningAgent agent) {
            verify(agent).chat(memoryId, message);
        } else if (entry.agent() instanceof LoveAgent agent) {
            verify(agent).chat(memoryId, message);
        } else if (entry.agent() instanceof ShoppingAgent agent) {
            verify(agent).chat(memoryId, message);
        } else if (entry.agent() instanceof XiaozhiAgent agent) {
            verify(agent).chat(memoryId, message);
        } else {
            fail("Unexpected AI entry");
        }
    }

    private PartnerMatchingController partnerController(PartnerMatchingAgent agent) {
        PartnerMatchingController controller = new PartnerMatchingController();
        ReflectionTestUtils.setField(controller, "partnerMatchingAgent", agent);
        ReflectionTestUtils.setField(controller, "statisticsService", mock(StatisticsService.class));
        ReflectionTestUtils.setField(controller, "contentSafetyService", safety);
        return controller;
    }

    private ChatForm form(String message) {
        ChatForm form = new ChatForm();
        form.setMemoryId(7L);
        form.setMessage(message);
        form.setUserId(99L);
        return form;
    }

    private record Entry(Object controller, Object agent, StatisticsService statistics,
                         BiFunction<ChatForm, Long, Flux<String>> chat) {
    }
}

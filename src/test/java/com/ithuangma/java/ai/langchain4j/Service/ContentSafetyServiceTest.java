package com.ithuangma.java.ai.langchain4j.Service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ithuangma.java.ai.langchain4j.Config.ContentSafetyProperties;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ContentSafetyServiceTest {
    private ContentSafetyProperties properties;
    private ContentSafetyService safety;

    @BeforeEach
    void setUp() {
        properties = new ContentSafetyProperties();
        properties.setSensitiveWords(List.of("笨蛋", "idiot", "a+b", "é"));
        properties.setHighRiskWords(List.of("高风险词", "danger"));
        safety = new ContentSafetyService(properties);
    }

    @Test
    void leavesNullEmptyAndSafeTextUnchanged() {
        assertNull(safety.filter(null, "test.input"));
        assertEquals("", safety.filter("", "test.input"));
        assertEquals("你好，世界！😀\n共同学习。", safety.filter("你好，世界！😀\n共同学习。", "test.input"));
    }

    @Test
    void keepsOptionalMatchingRequestMessagesNullOrEmpty() {
        assertNull(safety.filter(null, "matching-request"));
        assertEquals("", safety.filter("", "matching-request"));
        assertEquals("  ", safety.filter("  ", "matching-request"));
    }

    @Test
    void masksOrdinaryWordsLiterallyWithoutChangingOtherPunctuation() {
        assertEquals("你是**，请友善交流。***** ***",
                safety.filter("你是笨蛋，请友善交流。IdIoT a+b", "test.input"));
    }

    @Test
    void detectsCompatibilityCharactersIgnorablesAndCombiningSequences() {
        assertEquals("*****", safety.filter("ｉ\u200BD\uFE0Fi\u2060o\uFEFFt", "test.input"));
        assertEquals("*", safety.filter("e\u200B\u0301", "test.input"));
        assertThrows(BusinessException.class, () -> safety.filter("ＤＡ\u200BＮＧＥＲ", "test.input"));
        assertThrows(BusinessException.class, () -> safety.filter("高\u034F风\u0000险词", "test.input"));
    }

    @Test
    void rejectsHighRiskBeforeOrdinaryMaskingWithoutEchoingTheWord() {
        properties.setSensitiveWords(List.of("高风险词"));
        safety = new ContentSafetyService(properties);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> safety.filter("这是高风险词，private-input", "test.input"));

        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), failure.getCode());
        assertEquals("内容包含不适宜的信息，请调整后重试。", failure.getMessage());
        assertFalse(failure.getMessage().contains("高风险词"));
        assertFalse(failure.getDescription().contains("private-input"));
        assertNull(failure.getCause());
    }

    @Test
    void masksAllOverlappingOrdinaryMatches() {
        properties.setSensitiveWords(List.of("abc", "bcd"));
        safety = new ContentSafetyService(properties);

        assertEquals("****", safety.filter("abcd", "test.input"));
    }

    @Test
    void generatedHighRiskTextUsesAFriendlyFallback() {
        assertEquals(ContentSafetyService.GENERATED_FALLBACK,
                safety.filterGenerated("高风险词 private-output", "test.output"));
        assertEquals("请不要说**。", safety.filterGenerated("请不要说笨蛋。", "test.output"));
        assertNull(safety.filterGenerated(null, "test.output"));
    }

    @Test
    void disabledFilteringDoesNotRewriteContent() {
        properties.setEnabled(false);
        safety = new ContentSafetyService(properties);

        assertEquals("ＤＡＮＧＥＲ\u200B", safety.filter("ＤＡＮＧＥＲ\u200B", "test.input"));
        assertEquals("笨蛋", safety.filterGenerated("笨蛋", "test.output"));
    }

    @Test
    void ignoresEmptyDictionaryEntriesAndNormalizesConfiguredTerms() {
        properties.setSensitiveWords(java.util.Arrays.asList(null, "", " ", "ｉ\u200Bｄｉｏｔ"));
        properties.setHighRiskWords(null);
        safety = new ContentSafetyService(properties);

        assertEquals("*****", safety.filter("IDIOT", "test.input"));
        assertEquals("高风险词", safety.filter("高风险词", "test.input"));
    }

    @Test
    void buffersAllFragmentsBeforeEmittingAndDetectsCrossFragmentWords() {
        Sinks.Many<String> source = Sinks.many().unicast().onBackpressureBuffer();
        List<String> emitted = new ArrayList<>();
        safety.filterStream(source.asFlux(), "test.output").subscribe(emitted::add);

        source.tryEmitNext("高风");
        assertTrue(emitted.isEmpty());
        source.tryEmitNext("险词");
        assertTrue(emitted.isEmpty());
        source.tryEmitComplete();

        assertEquals(List.of(ContentSafetyService.GENERATED_FALLBACK), emitted);
        assertEquals(List.of("这是**。"), safety.filterStream(Flux.just("这是笨", "蛋。"), "test.output")
                .collectList().block(Duration.ofSeconds(1)));
    }

    @Test
    void completesTheUpstreamWithoutInterruptingInternalAgentWork() {
        AtomicInteger fragments = new AtomicInteger();
        Flux<String> source = Flux.just("高风险词", "最终回复").doOnNext(fragment -> fragments.incrementAndGet());

        assertEquals(List.of(ContentSafetyService.GENERATED_FALLBACK),
                safety.filterStream(source, "test.output").collectList().block(Duration.ofSeconds(1)));
        assertEquals(2, fragments.get());
    }

    @Test
    void keepsBuffersSubscriptionLocalAndEmitsAnEmptyCompletedReply() {
        Flux<String> filtered = safety.filterStream(Flux.just("笨", "蛋"), "test.output");

        assertEquals(List.of("**"), filtered.collectList().block(Duration.ofSeconds(1)));
        assertEquals(List.of("**"), filtered.collectList().block(Duration.ofSeconds(1)));
        assertEquals(List.of(""), safety.filterStream(Flux.empty(), "test.output")
                .collectList().block(Duration.ofSeconds(1)));
    }

    @Test
    void discardsPartialTextAndDoesNotExposeProviderErrors() {
        Flux<String> source = Flux.concat(Flux.just("尚未审查的内容"),
                Flux.error(new IllegalStateException("private-provider-error token=private-token")));

        BusinessException failure = assertThrows(BusinessException.class, () -> safety
                .filterStream(source, "test.output").collectList().block(Duration.ofSeconds(1)));

        assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), failure.getCode());
        assertEquals("AI服务暂时不可用，请稍后重试。", failure.getMessage());
        assertFalse(failure.getMessage().contains("private-provider"));
        assertFalse(failure.getDescription().contains("private-token"));
        assertNull(failure.getCause());
    }

    @Test
    void logsOnlySafeSceneAndHitCountsWithoutInputOrException() {
        Logger logger = (Logger) LoggerFactory.getLogger(ContentSafetyService.class);
        ListAppender<ILoggingEvent> events = new ListAppender<>();
        events.start();
        logger.addAppender(events);
        try {
            safety.filterGenerated("笨蛋 高风险词 private-password private-token", "test.output\nprivate-token");

            assertEquals(1, events.list.size());
            ILoggingEvent event = events.list.get(0);
            String message = event.getFormattedMessage();
            assertTrue(message.contains("sensitiveHits=1"));
            assertTrue(message.contains("highRiskHits=1"));
            assertFalse(message.contains("笨蛋"));
            assertFalse(message.contains("高风险词"));
            assertFalse(message.contains("private-"));
            assertNull(event.getThrowableProxy());
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }
}

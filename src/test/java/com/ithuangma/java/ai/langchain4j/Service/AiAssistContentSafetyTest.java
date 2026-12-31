package com.ithuangma.java.ai.langchain4j.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ithuangma.java.ai.langchain4j.Config.ContentSafetyProperties;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.IntroductionRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.PartnerRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.ProfileDraft;
import com.ithuangma.java.ai.langchain4j.entity.UserProfile;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.TeamMemberRelationMapper;
import com.ithuangma.java.ai.langchain4j.mapper.TeamProfileMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import com.ithuangma.java.ai.langchain4j.matching.MatchResult;
import com.ithuangma.java.ai.langchain4j.matching.MultiDimensionMatcher;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AiAssistContentSafetyTest {
    private final ChatLanguageModel model = mock(ChatLanguageModel.class);
    private final UserProfileService profiles = mock(UserProfileService.class);
    private final MultiDimensionMatcher matcher = mock(MultiDimensionMatcher.class);
    private final UserSafetyService userSafety = mock(UserSafetyService.class);
    private AiAssistService service;

    @BeforeEach
    void setUp() {
        ContentSafetyProperties properties = new ContentSafetyProperties();
        properties.setSensitiveWords(List.of("笨蛋"));
        properties.setHighRiskWords(List.of("高风险词"));
        service = new AiAssistService(model, profiles, matcher, mock(TeamCollaborationAccess.class),
                mock(TeamProfileMapper.class), mock(TeamMemberRelationMapper.class), mock(UserMapper.class),
                mock(MongoTemplate.class), new ObjectMapper());
        ReflectionTestUtils.setField(service, "contentSafetyService", new ContentSafetyService(properties));
        ReflectionTestUtils.setField(service, "userSafetyService", userSafety);
    }

    @Test
    void sanitizesDraftContextWithoutChangingTheProvidedDraft() {
        reply("{\"content\":\"你好，笨蛋。\"}");
        ProfileDraft draft = new ProfileDraft("INTJ", "笨蛋", "阅读", null, null, null);

        AiGeneratedContent result = service.profileIntroduction(8L, new IntroductionRequest(draft));

        assertEquals("你好，**。", result.content());
        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        String context = ((UserMessage) request.getValue().messages().get(1)).singleText();
        assertFalse(context.contains("笨蛋"));
        assertTrue(context.contains("**"));
        assertEquals("笨蛋", draft.tags());
        verify(profiles, never()).saveUserProfile(any());
    }

    @Test
    void rejectsHighRiskDraftBeforeCallingTheModel() {
        ProfileDraft draft = new ProfileDraft(null, "高\u200B风险词", null, null, null, null);

        assertThrows(BusinessException.class,
                () -> service.profileIntroduction(8L, new IntroductionRequest(draft)));

        verifyNoInteractions(model);
    }

    @Test
    void checksDecodedGeneratedTextBeforePlainTextTruncation() {
        reply("{\"content\":\"" + "安".repeat(510) + "高风险词\"}");

        AiGeneratedContent result = service.profileIntroduction(8L,
                new IntroductionRequest(new ProfileDraft(null, null, null, null, null, null)));

        assertEquals(ContentSafetyService.GENERATED_FALLBACK, result.content());
    }

    @Test
    void unsafeGeneratedReasonDoesNotChangeOriginalScoresOrStoredProfiles() {
        UserProfile self = UserProfile.builder().userId(8L).interests("笨蛋").build();
        UserProfile target = UserProfile.builder().userId(9L).interests("阅读").build();
        when(profiles.getUserProfileByUserId(8L)).thenReturn(self);
        when(profiles.getUserProfileByUserId(9L)).thenReturn(target);
        when(matcher.scorePartnerMatch(self, target, "friend")).thenReturn(new MatchResult(0.73,
                List.of(new MatchResult.DimensionScore("MBTI", 0.8, 1.0))));
        reply("{\"reason\":\"高风险词\"}");

        AiGeneratedContent result = service.partnerReason(8L, 9L, new PartnerRequest("friend"));

        assertFalse(result.content().contains("高风险词"));
        assertTrue(result.content().contains(ContentSafetyService.GENERATED_FALLBACK));
        assertEquals(0.73, result.matchScore());
        assertEquals(Map.of("MBTI", 0.8), result.dimensionScores());
        assertEquals("笨蛋", self.getInterests());
        verify(matcher).scorePartnerMatch(self, target, "friend");
        verify(userSafety).requireInteraction(8L, 9L);
        verify(userSafety, never()).requireMatch(any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void blockedOrInactivePartnerCannotGenerateEitherKindOfDraft(boolean icebreaker) {
        doThrow(new BusinessException("暂时无法与该用户互动", ErrorCode.FORBIDDEN.getCode(), ""))
                .when(userSafety).requireInteraction(8L, 9L);

        assertThrows(BusinessException.class, () -> {
            if (icebreaker) {
                service.partnerIcebreaker(8L, 9L, new PartnerRequest("friend"));
            } else {
                service.partnerReason(8L, 9L, new PartnerRequest("friend"));
            }
        });

        verifyNoInteractions(profiles, matcher, model);
        verify(userSafety, never()).requireMatch(any(), any());
    }

    @Test
    void providerFailureHasAFriendlyMessageWithoutTheOriginalCause() {
        when(model.chat(any(ChatRequest.class)))
                .thenThrow(new IllegalStateException("private-provider private-token"));

        BusinessException failure = assertThrows(BusinessException.class, () -> service.profileIntroduction(8L,
                new IntroductionRequest(new ProfileDraft(null, null, null, null, null, null))));

        assertEquals("AI生成暂时不可用，请稍后重试；尚未保存或发布任何内容", failure.getMessage());
        assertFalse(failure.getDescription().contains("private-"));
        assertNull(failure.getCause());
    }

    private void reply(String content) {
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from(content)).build());
    }
}

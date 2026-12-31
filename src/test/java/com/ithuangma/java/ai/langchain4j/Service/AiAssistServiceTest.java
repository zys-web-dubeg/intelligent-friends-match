package com.ithuangma.java.ai.langchain4j.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ithuangma.java.ai.langchain4j.Config.ContentSafetyProperties;
import com.ithuangma.java.ai.langchain4j.Story.ChatMessage;
import com.ithuangma.java.ai.langchain4j.Story.ChatSession;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.IntroductionRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.PartnerRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.PlanRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.ProfileDraft;
import com.ithuangma.java.ai.langchain4j.entity.TeamMemberRelation;
import com.ithuangma.java.ai.langchain4j.entity.TeamProfile;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.entity.UserProfile;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.TeamMemberRelationMapper;
import com.ithuangma.java.ai.langchain4j.mapper.TeamProfileMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import com.ithuangma.java.ai.langchain4j.matching.MatchResult;
import com.ithuangma.java.ai.langchain4j.matching.MultiDimensionMatcher;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AiAssistServiceTest {
    private final ChatLanguageModel model = mock(ChatLanguageModel.class);
    private final UserProfileService profiles = mock(UserProfileService.class);
    private final MultiDimensionMatcher matcher = mock(MultiDimensionMatcher.class);
    private final TeamCollaborationAccess access = mock(TeamCollaborationAccess.class);
    private final TeamProfileMapper teams = mock(TeamProfileMapper.class);
    private final TeamMemberRelationMapper members = mock(TeamMemberRelationMapper.class);
    private final UserMapper users = mock(UserMapper.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private AiAssistService service;

    @BeforeEach
    void setUp() {
        service = new AiAssistService(model, profiles, matcher, access, teams, members, users, mongo,
                new ObjectMapper());
        ReflectionTestUtils.setField(service, "contentSafetyService",
                new ContentSafetyService(new ContentSafetyProperties()));
        ReflectionTestUtils.setField(service, "userSafetyService", mock(UserSafetyService.class));
    }

    @Test
    void reasonUsesTheExistingMatcherAndOnlyWhitelistedProfileContext() {
        partnerProfiles();
        reply("{\"commonInterests\":\"摄影\",\"similarities\":\"都喜欢摄影\","
                + "\"complementarity\":\"暂无确定依据\",\"reason\":\"可先交流摄影体验\"}");

        AiGeneratedContent result = service.partnerReason(8L, 9L, new PartnerRequest("friend"));

        assertEquals(0.73, result.matchScore());
        assertEquals(Map.of("MBTI", 0.8), result.dimensionScores());
        assertTrue(result.content().contains("共同兴趣"));
        assertTrue(result.content().contains("相似"));
        assertTrue(result.content().contains("互补"));
        assertTrue(result.content().contains("交友"));
        verify(matcher).scorePartnerMatch(any(UserProfile.class), any(UserProfile.class), eq("friend"));
        ChatRequest request = capturedRequest();
        assertEquals(2, request.messages().size());
        assertInstanceOf(SystemMessage.class, request.messages().get(0));
        String context = ((UserMessage) request.messages().get(1)).singleText();
        assertTrue(context.contains("0.73"));
        assertTrue(context.contains("摄影"));
        assertFalse(context.contains("secret-avatar"));
        assertFalse(context.contains("userId"));
        assertNull(request.parameters().modelName());
        assertTrue(request.parameters().maxOutputTokens() <= 1800);
        assertTrue(request.parameters().toolSpecifications() == null
                || request.parameters().toolSpecifications().isEmpty());
        verify(profiles, never()).saveUserProfile(any());
        verifyNoInteractions(mongo, teams, members, users);
    }

    @Test
    void malformedIcebreakerJsonFallsBackWithoutEchoingProviderOutput() {
        partnerProfiles();
        reply("<script>alert('private-provider-output')</script> not json");

        AiGeneratedContent result = service.partnerIcebreaker(8L, 9L, new PartnerRequest("friend"));

        assertNotNull(result.opening());
        assertFalse(result.opening().isBlank());
        assertTrue(result.content().contains("话题"));
        assertTrue(result.content().contains("活动建议"));
        assertFalse(result.content().contains("private-provider-output"));
        assertFalse(result.content().contains("<"));
    }

    @Test
    void validIcebreakerHasAPlainTextOpeningAndTwoOrThreeTopics() {
        partnerProfiles();
        reply("{\"opening\":\"<b>你好</b>，最近拍过什么有趣的照片？\","
                + "\"topics\":[\"喜欢拍什么\",\"近期作品\"],\"activity\":\"分享一张喜欢的照片\"}");

        AiGeneratedContent result = service.partnerIcebreaker(8L, 9L, new PartnerRequest("friend"));

        assertEquals("你好，最近拍过什么有趣的照片？", result.opening());
        assertFalse(result.content().contains("<b>"));
        assertTrue(result.content().contains("近期作品"));
    }

    @Test
    void rejectsAnonymousInvalidIdsAndUnsupportedDirectionsBeforeReadingProfiles() {
        assertCode(ErrorCode.NOT_LOGIN, () -> service.partnerReason(null, 9L, new PartnerRequest("friend")));
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.partnerReason(8L, 0L, new PartnerRequest("friend")));
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.partnerReason(8L, 8L, new PartnerRequest("friend")));
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.partnerReason(8L, 9L, new PartnerRequest("unknown")));
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.partnerReason(8L, 9L, null));
        verifyNoInteractions(profiles, matcher, model);
    }

    @Test
    void membershipIsCheckedBeforeAnyTeamRosterOrMongoRead() {
        when(access.requireMember(10L, 8L)).thenThrow(new BusinessException(ErrorCode.NO_AUTH));

        assertCode(ErrorCode.NO_AUTH, () -> service.teamSummary(8L, 10L));
        assertCode(ErrorCode.NO_AUTH, () -> service.teamPlan(8L, 10L, new PlanRequest("完成读书分享")));

        verifyNoInteractions(teams, members, users, mongo, model);
    }

    @Test
    void emptyTeamHistoryReturnsFiveExplicitEmptySectionsWithoutCallingTheModel() {
        team();

        AiGeneratedContent result = service.teamSummary(8L, 10L);

        assertEquals(0, result.messageCount());
        assertEquals(5, result.content().lines().filter(line -> line.matches("^[1-5][.] .*")).count());
        assertTrue(result.content().contains("1. 讨论主题"));
        assertTrue(result.content().contains("2. 已经达成的共识"));
        assertTrue(result.content().contains("3. 待解决问题"));
        assertTrue(result.content().contains("4. 待办事项"));
        assertTrue(result.content().contains("5. 下一步建议"));
        assertTrue(result.content().contains("暂无"));
        InOrder order = inOrder(access, teams, mongo);
        order.verify(access).requireMember(10L, 8L);
        order.verify(teams).selectById(10L);
        order.verify(mongo).findOne(any(Query.class), eq(ChatSession.class), eq("chat_sessions"));
        verifyNoInteractions(model);
    }

    @Test
    void historyUsesAScopedSliceAndNeverPassesMetadataOrForeignMembers() {
        team();
        List<ChatMessage> history = new java.util.ArrayList<>(IntStream.range(0, 55)
                .mapToObj(index -> ChatMessage.builder().senderId("8").senderType("HUMAN")
                        .content(index == 0 ? "old-private-marker" : "讨论" + index)
                        .meta(Map.of("private", "secret-message-meta")).build()).toList());
        history.add(ChatMessage.builder().senderId("999").senderType("HUMAN")
                .content("foreign-user-marker").build());
        history.add(ChatMessage.builder().senderId("ai_assistant").senderType("AI")
                .content("ai-unconfirmed-marker").build());
        when(mongo.findOne(any(Query.class), eq(ChatSession.class), eq("chat_sessions")))
                .thenReturn(session("10", history));
        reply("{}");

        AiGeneratedContent result = service.teamSummary(8L, 10L);

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).findOne(query.capture(), eq(ChatSession.class), eq("chat_sessions"));
        assertEquals("10", query.getValue().getQueryObject().getString("_id"));
        assertEquals("10", query.getValue().getQueryObject().getString("teamId"));
        assertEquals("GROUP", query.getValue().getQueryObject().getString("type"));
        assertEquals(-50, ((org.bson.Document) query.getValue().getFieldsObject().get("messages")).get("$slice"));
        String context = ((UserMessage) capturedRequest().messages().get(1)).singleText();
        assertFalse(context.contains("old-private-marker"));
        assertFalse(context.contains("foreign-user-marker"));
        assertFalse(context.contains("ai-unconfirmed-marker"));
        assertFalse(context.contains("secret-message-meta"));
        assertFalse(context.contains("secret-password"));
        assertFalse(context.contains("other-team-member"));
        assertTrue(result.messageCount() <= 50);
        verifyNoMoreInteractions(mongo);
    }

    @Test
    void mismatchedMongoSessionFailsClosedWithoutCallingTheModel() {
        team();
        when(mongo.findOne(any(Query.class), eq(ChatSession.class), eq("chat_sessions")))
                .thenReturn(session("20", List.of(ChatMessage.builder().senderId("8")
                        .senderType("HUMAN").content("foreign-team-secret").build())));

        assertCode(ErrorCode.NO_AUTH, () -> service.teamSummary(8L, 10L));

        verifyNoInteractions(model);
    }

    @Test
    void planNeverUsesInventedAssigneesAndRequiresVerifiableSelfAssignmentEvidence() {
        team();
        when(mongo.findOne(any(Query.class), eq(ChatSession.class), eq("chat_sessions")))
                .thenReturn(session("10", List.of(ChatMessage.builder().senderId("8")
                        .senderType("HUMAN").content("我负责整理阅读资料").build())));
        reply("{\"objective\":\"完成读书分享\",\"dailyTasks\":[\"第1天：整理阅读资料\"],"
                + "\"assignments\":[{\"memberRef\":\"invented\",\"task\":\"准备分享\",\"evidence\":\"我负责整理阅读资料\"},"
                + "{\"memberRef\":\"M1\",\"task\":\"整理阅读资料\",\"evidence\":\"我负责整理阅读资料\"},"
                + "{\"memberRef\":\"M1\",\"task\":\"准备幻灯片\",\"evidence\":\"我负责准备幻灯片\"}],"
                + "\"checkpoints\":[\"每日复核进度\"],\"completionCriteria\":[\"阅读资料经成员核对\"]}");

        AiGeneratedContent result = service.teamPlan(8L, 10L, new PlanRequest("完成读书分享"));

        assertEquals(5, result.content().lines().filter(line -> line.matches("^[1-5][.] .*")).count());
        assertTrue(result.content().contains("1. 阶段目标"));
        assertTrue(result.content().contains("2. 每日任务"));
        assertTrue(result.content().contains("3. 建议负责人"));
        assertTrue(result.content().contains("4. 检查节点"));
        assertTrue(result.content().contains("5. 完成标准"));
        assertTrue(result.content().contains("第1天：整理阅读资料"));
        assertTrue(result.content().contains("每日复核进度"));
        assertTrue(result.content().contains("阅读资料经成员核对"));
        assertTrue(result.content().contains("建议负责人：小林"));
        assertTrue(result.content().contains("待认领"));
        assertFalse(result.content().contains("invented"));
        verify(mongo).findOne(any(Query.class), eq(ChatSession.class), eq("chat_sessions"));
        verifyNoMoreInteractions(mongo);
        verify(profiles, never()).saveUserProfile(any());
    }

    @Test
    void introductionUsesDraftWithoutLoadingOrSavingTheProfileAndCapsCharacters() {
        reply("{\"content\":\"" + "你好".repeat(350) + "\"}");

        AiGeneratedContent result = service.profileIntroduction(8L, new IntroductionRequest(
                new ProfileDraft("INTJ", "摄影", "阅读", null, null, "直接")));

        assertTrue(result.content().length() <= 500);
        verifyNoInteractions(profiles, matcher, mongo);
    }

    @Test
    void introductionWithoutDraftReadsOnlyTheLoggedInUsersProfile() {
        when(profiles.getUserProfileByUserId(8L)).thenReturn(UserProfile.builder().userId(8L)
                .interests("摄影").avatar("secret-avatar").build());
        reply("{\"content\":\"我喜欢摄影，期待交流。\"}");

        assertTrue(service.profileIntroduction(8L, null).content().contains("摄影"));

        verify(profiles).getUserProfileByUserId(8L);
        verifyNoMoreInteractions(profiles);
        assertFalse(((UserMessage) capturedRequest().messages().get(1)).singleText().contains("secret-avatar"));
    }

    @Test
    void plainTextSanitizationPreservesChineseEnglishAndWhitespaceWithoutExecutingMarkup() throws Exception {
        String generated = "<script>provider-secret</script><style>secret-style</style>"
                + "<b>你好</b> [Spring Boot](https://example.test) INTJ plan copy tests 中文。\n"
                + "\t保持换行\u0001\u202E\u2066 javascript:alert(1) data:text/html,secret";
        reply(new ObjectMapper().writeValueAsString(Map.of("content", generated)));

        AiGeneratedContent result = service.profileIntroduction(8L,
                new IntroductionRequest(new ProfileDraft("INTJ", null, "阅读", null, null, null)));

        assertEquals("你好 Spring Boot INTJ plan copy tests 中文。\n\t保持换行", result.content());
        verifyNoInteractions(profiles, mongo);
    }

    @Test
    void commonInterestsSplitAtNewlinesRatherThanDeletingEnglishLetters() {
        partnerProfiles();
        when(profiles.getUserProfileByUserId(8L)).thenReturn(UserProfile.builder().userId(8L)
                .interests("[\"Spring Boot\",\"阅读\"]\n摄影").build());
        when(profiles.getUserProfileByUserId(9L)).thenReturn(UserProfile.builder().userId(9L)
                .interests("Spring Boot\n摄影").build());
        reply("{}");

        AiGeneratedContent result = service.partnerReason(8L, 9L, new PartnerRequest("friend"));

        assertTrue(result.content().contains("共同兴趣：Spring Boot、摄影"));
    }

    @Test
    void generatedSectionNumbersCannotAddMoreSummaryHeadings() {
        team();
        when(mongo.findOne(any(Query.class), eq(ChatSession.class), eq("chat_sessions")))
                .thenReturn(session("10", List.of(ChatMessage.builder().senderId("8")
                        .senderType("HUMAN").content("今天讨论阅读计划").build())));
        reply("{\"topics\":\"1. 阅读计划\\n  2. 确定阅读节奏\",\"agreements\":\"待确认\","
                + "\"openQuestions\":\"待确认\",\"todos\":\"待确认\",\"nextSteps\":\"核对计划\"}");

        AiGeneratedContent result = service.teamSummary(8L, 10L);

        assertEquals(5, result.content().lines().filter(line -> line.matches("^[1-5][.] .*")).count());
        assertTrue(result.content().contains("- 阅读计划"));
        assertTrue(result.content().contains("- 确定阅读节奏"));
    }

    @Test
    void validatesGoalAndEveryProfileFieldBeforeCallingTheModel() {
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.teamPlan(8L, 10L, new PlanRequest("   ")));
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.teamPlan(8L, 10L, new PlanRequest("目".repeat(501))));
        List<ProfileDraft> drafts = List.of(
                new ProfileDraft("I".repeat(17), null, null, null, null, null),
                new ProfileDraft(null, "标".repeat(1001), null, null, null, null),
                new ProfileDraft(null, null, "趣".repeat(1001), null, null, null),
                new ProfileDraft(null, null, null, "偏".repeat(1001), null, null),
                new ProfileDraft(null, null, null, null, "性".repeat(1001), null),
                new ProfileDraft(null, null, null, null, null, "沟".repeat(501)));
        for (ProfileDraft draft : drafts) {
            assertCode(ErrorCode.PARAMS_ERROR, () -> service.profileIntroduction(8L, new IntroductionRequest(draft)));
        }
        verifyNoInteractions(model, profiles, teams, mongo);
    }

    @Test
    void providerFailuresAreFriendlyAndReleaseThePerUserGenerationGuard() {
        IntroductionRequest request = new IntroductionRequest(new ProfileDraft(null, null, "阅读", null, null, null));
        when(model.chat(any(ChatRequest.class))).thenThrow(new IllegalStateException("provider-secret-api-key"));

        BusinessException failure = assertThrows(BusinessException.class, () -> service.profileIntroduction(8L, request));

        assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), failure.getCode());
        assertFalse(failure.getDescription().contains("provider-secret"));
        assertNull(failure.getCause());
        reply("{\"content\":\"我喜欢阅读。\"}");
        assertEquals("我喜欢阅读。", service.profileIntroduction(8L, request).content());
    }

    @Test
    void rejectsASecondGenerationForTheSameUserWhileTheFirstIsRunning() {
        IntroductionRequest request = new IntroductionRequest(new ProfileDraft(null, null, "阅读", null, null, null));
        when(model.chat(any(ChatRequest.class))).thenAnswer(invocation -> {
            assertCode(ErrorCode.FORBIDDEN, () -> service.profileIntroduction(8L, request));
            return ChatResponse.builder().aiMessage(AiMessage.from("{\"content\":\"我喜欢阅读。\"}")).build();
        });

        assertEquals("我喜欢阅读。", service.profileIntroduction(8L, request).content());

        verify(model).chat(any(ChatRequest.class));
    }

    private void partnerProfiles() {
        when(profiles.getUserProfileByUserId(8L)).thenReturn(UserProfile.builder().id(80L).userId(8L)
                .mbtiType("INTJ").interests("摄影").avatar("secret-avatar").build());
        when(profiles.getUserProfileByUserId(9L)).thenReturn(UserProfile.builder().id(90L).userId(9L)
                .mbtiType("INTJ").interests("摄影").build());
        when(matcher.scorePartnerMatch(any(UserProfile.class), any(UserProfile.class), eq("friend")))
                .thenReturn(new MatchResult(0.73, List.of(new MatchResult.DimensionScore("MBTI", 0.8, 0.15))));
    }

    private void team() {
        when(access.requireMember(10L, 8L)).thenReturn(TeamMemberRelation.builder().teamId(10L).userId(8L).build());
        when(teams.selectById(10L)).thenReturn(TeamProfile.builder().id(10L).name("读书队").build());
        when(members.selectList(any())).thenReturn(List.of(
                TeamMemberRelation.builder().teamId(10L).userId(8L).role("admin").build(),
                TeamMemberRelation.builder().teamId(20L).userId(99L).role("member").build()));
        User user = new User();
        user.setId(8L);
        user.setUsername("小林");
        user.setPassword("secret-password");
        User foreign = new User();
        foreign.setId(99L);
        foreign.setUsername("other-team-member");
        when(users.selectList(any())).thenReturn(List.of(user, foreign));
    }

    private ChatSession session(String teamId, List<ChatMessage> messages) {
        return ChatSession.builder().id(teamId).sessionId(teamId).type("GROUP").teamId(teamId)
                .messages(messages).build();
    }

    private void reply(String json) {
        doReturn(ChatResponse.builder().aiMessage(AiMessage.from(json)).build())
                .when(model).chat(any(ChatRequest.class));
    }

    private ChatRequest capturedRequest() {
        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        return request.getValue();
    }

    private void assertCode(ErrorCode code, org.junit.jupiter.api.function.Executable action) {
        assertEquals(code.getCode(), assertThrows(BusinessException.class, action).getCode());
    }
}

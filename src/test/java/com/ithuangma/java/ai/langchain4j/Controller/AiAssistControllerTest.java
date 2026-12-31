package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Service.AiAssistService;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.IntroductionRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.PartnerRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.PlanRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.ProfileDraft;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AiAssistControllerTest {
    private AiAssistService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(AiAssistService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AiAssistController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void reasonRouteUsesLoginIdentityAndReturnsTheFixedResponseShape() throws Exception {
        when(service.partnerReason(8L, 9L, new PartnerRequest("friend")))
                .thenReturn(new AiGeneratedContent("伙伴推荐理由", "共同兴趣：阅读", null,
                        0.73, Map.of("MBTI", 0.8), null));

        mvc.perform(post("/api/v1/ai/partners/9/reason").requestAttr("userId", 8L)
                        .param("userId", "99").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"matchType\":\"friend\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.title").value("伙伴推荐理由"))
                .andExpect(jsonPath("$.data.content").value("共同兴趣：阅读"))
                .andExpect(jsonPath("$.data.matchScore").value(0.73))
                .andExpect(jsonPath("$.data.dimensionScores.MBTI").value(0.8));

        verify(service).partnerReason(8L, 9L, new PartnerRequest("friend"));
        verifyNoMoreInteractions(service);
    }

    @Test
    void icebreakerRouteReturnsAnApplicableOpening() throws Exception {
        when(service.partnerIcebreaker(8L, 9L, new PartnerRequest("friend")))
                .thenReturn(new AiGeneratedContent("破冰开场与话题", "话题：近期阅读", "你好，最近在读什么？",
                        null, null, null));

        mvc.perform(post("/api/v1/ai/partners/9/icebreaker").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"matchType\":\"friend\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.opening").value("你好，最近在读什么？"));

        verify(service).partnerIcebreaker(8L, 9L, new PartnerRequest("friend"));
    }

    @Test
    void introductionRouteDeserializesOnlyTheProfileDraftFields() throws Exception {
        IntroductionRequest body = new IntroductionRequest(new ProfileDraft("INTJ", "阅读", "摄影",
                "安静交流", "认真", "直接"));
        when(service.profileIntroduction(8L, body)).thenReturn(content("个人介绍草稿"));

        mvc.perform(post("/api/v1/ai/profile/introduction").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profile\":{\"mbtiType\":\"INTJ\",\"tags\":\"阅读\",\"interests\":\"摄影\","
                                + "\"preferences\":\"安静交流\",\"personalityTraits\":\"认真\",\"communicationStyle\":\"直接\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("个人介绍草稿"));

        verify(service).profileIntroduction(8L, body);
    }

    @Test
    void introductionRouteAcceptsNoDraft() throws Exception {
        when(service.profileIntroduction(8L, null)).thenReturn(content("个人介绍草稿"));

        mvc.perform(post("/api/v1/ai/profile/introduction").requestAttr("userId", 8L))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));

        verify(service).profileIntroduction(8L, null);
    }

    @Test
    void summaryRouteAcceptsAnEmptyBody() throws Exception {
        when(service.teamSummary(8L, 10L)).thenReturn(new AiGeneratedContent("队伍聊天总结",
                "暂无可总结的本队成员文本消息。", null, null, null, 0));

        mvc.perform(post("/api/v1/ai/teams/10/summary").requestAttr("userId", 8L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messageCount").value(0));

        verify(service).teamSummary(8L, 10L);
    }

    @Test
    void planRouteAcceptsAGoalWithoutCreatingTasks() throws Exception {
        when(service.teamPlan(8L, 10L, new PlanRequest("完成读书分享")))
                .thenReturn(content("团队计划草稿"));

        mvc.perform(post("/api/v1/ai/teams/10/plan").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"goal\":\"完成读书分享\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("团队计划草稿"));

        verify(service).teamPlan(8L, 10L, new PlanRequest("完成读书分享"));
        verifyNoMoreInteractions(service);
    }

    @Test
    void missingLoginCannotBeReplacedByRequestParametersAndHasAFriendlyDescription() throws Exception {
        when(service.partnerReason(null, 9L, new PartnerRequest("friend")))
                .thenThrow(new BusinessException(ErrorCode.NOT_LOGIN, "请先登录后再生成内容"));

        mvc.perform(post("/api/v1/ai/partners/9/reason").param("userId", "8")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"matchType\":\"friend\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ErrorCode.NOT_LOGIN.getCode()))
                .andExpect(jsonPath("$.description").value("请先登录后再生成内容"));

        verify(service).partnerReason(null, 9L, new PartnerRequest("friend"));
    }

    private AiGeneratedContent content(String title) {
        return new AiGeneratedContent(title, "仅为草稿，不会自动保存。", null, null, null, null);
    }
}

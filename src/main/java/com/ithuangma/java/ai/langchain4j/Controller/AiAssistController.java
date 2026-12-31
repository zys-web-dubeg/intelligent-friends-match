package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.AiAssistService;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.IntroductionRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.PartnerRequest;
import com.ithuangma.java.ai.langchain4j.dto.AiGeneratedContent.PlanRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
public class AiAssistController {
    private final AiAssistService aiAssistService;

    public AiAssistController(AiAssistService aiAssistService) {
        this.aiAssistService = aiAssistService;
    }

    @PostMapping("/partners/{targetUserId}/reason")
    public Result<AiGeneratedContent> reason(
            @RequestAttribute(value = "userId", required = false) Long userId,
            @PathVariable("targetUserId") Long targetUserId,
            @RequestBody(required = false) PartnerRequest body) {
        return Result.ok(aiAssistService.partnerReason(userId, targetUserId, body));
    }

    @PostMapping("/partners/{targetUserId}/icebreaker")
    public Result<AiGeneratedContent> icebreaker(
            @RequestAttribute(value = "userId", required = false) Long userId,
            @PathVariable("targetUserId") Long targetUserId,
            @RequestBody(required = false) PartnerRequest body) {
        return Result.ok(aiAssistService.partnerIcebreaker(userId, targetUserId, body));
    }

    @PostMapping("/profile/introduction")
    public Result<AiGeneratedContent> introduction(
            @RequestAttribute(value = "userId", required = false) Long userId,
            @RequestBody(required = false) IntroductionRequest body) {
        return Result.ok(aiAssistService.profileIntroduction(userId, body));
    }

    @PostMapping("/teams/{teamId}/summary")
    public Result<AiGeneratedContent> summary(
            @RequestAttribute(value = "userId", required = false) Long userId,
            @PathVariable("teamId") Long teamId) {
        return Result.ok(aiAssistService.teamSummary(userId, teamId));
    }

    @PostMapping("/teams/{teamId}/plan")
    public Result<AiGeneratedContent> plan(
            @RequestAttribute(value = "userId", required = false) Long userId,
            @PathVariable("teamId") Long teamId,
            @RequestBody(required = false) PlanRequest body) {
        return Result.ok(aiAssistService.teamPlan(userId, teamId, body));
    }
}

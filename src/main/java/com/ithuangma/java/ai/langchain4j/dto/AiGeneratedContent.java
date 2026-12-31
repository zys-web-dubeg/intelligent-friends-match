package com.ithuangma.java.ai.langchain4j.dto;

import java.util.Map;

public record AiGeneratedContent(String title, String content, String opening, Double matchScore,
                                 Map<String, Double> dimensionScores, Integer messageCount) {
    public record PartnerRequest(String matchType) {
    }

    public record IntroductionRequest(ProfileDraft profile) {
    }

    public record ProfileDraft(String mbtiType, String tags, String interests, String preferences,
                               String personalityTraits, String communicationStyle) {
    }

    public record PlanRequest(String goal) {
    }
}

package com.ithuangma.java.ai.langchain4j.websocket;

import org.springframework.stereotype.Component;
import java.util.regex.Pattern;

@Component
public class TeamAiTriggerPolicy {
    private static final Pattern MENTION = Pattern.compile(
            "(?<![a-z0-9_.+%@-])[@＠][\\s\\p{Zs}]*(?:ai(?:[\\s\\p{Zs}]*(?:助手|小智))?|助手|小智)(?![a-z0-9_@.])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DIRECT_CALL = Pattern.compile(
            "^[\\s\\p{Zs}]*ai[\\s\\p{Zs}]*(?:助手|小智)", Pattern.CASE_INSENSITIVE);

    public boolean shouldAIParticipate(String content) {
        if (content == null || content.trim().isEmpty()) {
            return false;
        }

        return MENTION.matcher(content).find() || DIRECT_CALL.matcher(content).find();
    }
}

package com.ithuangma.java.ai.langchain4j.Config;

import dev.langchain4j.model.chat.ChatLanguageModel;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TeamChatAssistantConfig {

    @Bean("teamChatModel")
    public ChatLanguageModel teamChatModel(@Qualifier("qwenChatModel") ChatLanguageModel chatLanguageModel) {
        return chatLanguageModel;
    }
}

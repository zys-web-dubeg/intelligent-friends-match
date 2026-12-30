package com.ithuangma.java.ai.langchain4j.Config;

import com.ithuangma.java.ai.langchain4j.Service.UserService;
import com.ithuangma.java.ai.langchain4j.Service.TeamService;
import com.ithuangma.java.ai.langchain4j.assistant.TeamChatAssistant;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.community.dashscope.spring.AutoConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class TeamChatAssistantConfigTest {
    @Test
    void teamModelCoexistsWithDashScopeAutoConfiguration() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(AutoConfig.class))
                .withUserConfiguration(TeamChatAssistantConfig.class, TeamChatAssistant.class)
                .withBean(MongoTemplate.class, () -> mock(MongoTemplate.class))
                .withBean(UserService.class, () -> mock(UserService.class))
                .withBean(TeamService.class, () -> mock(TeamService.class))
                .withPropertyValues(
                        "langchain4j.community.dashscope.chat-model.api-key=team-test-key",
                        "langchain4j.community.dashscope.chat-model.model-name=team-test-model")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(TeamChatAssistant.class);
                    assertThat(context.getBean("teamChatModel")).isSameAs(context.getBean("qwenChatModel"));
                });
    }

    @Test
    void teamAssistantUsesTheExistingConfiguredModelWithoutLocalOllama() {
        ChatLanguageModel configuredModel = mock(ChatLanguageModel.class);
        new ApplicationContextRunner()
                .withUserConfiguration(TeamChatAssistantConfig.class, TeamChatAssistant.class)
                .withBean("qwenChatModel", ChatLanguageModel.class, () -> configuredModel)
                .withBean(MongoTemplate.class, () -> mock(MongoTemplate.class))
                .withBean(UserService.class, () -> mock(UserService.class))
                .withBean(TeamService.class, () -> mock(TeamService.class))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(TeamChatAssistant.class);
                    assertThat(context.getBean("teamChatModel")).isSameAs(configuredModel);
                    assertThat(ReflectionTestUtils.getField(context.getBean(TeamChatAssistant.class), "chatModel"))
                            .isSameAs(configuredModel);
                });
    }
}

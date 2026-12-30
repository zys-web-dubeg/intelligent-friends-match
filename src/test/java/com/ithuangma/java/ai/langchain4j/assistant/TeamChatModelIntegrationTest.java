package com.ithuangma.java.ai.langchain4j.assistant;

import com.alibaba.dashscope.exception.ApiException;
import com.ithuangma.java.ai.langchain4j.Config.TeamChatAssistantConfig;
import com.ithuangma.java.ai.langchain4j.Service.UserService;
import com.ithuangma.java.ai.langchain4j.Service.TeamService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ithuangma.java.ai.langchain4j.Story.ChatMessage;
import com.ithuangma.java.ai.langchain4j.Story.ChatSession;
import com.ithuangma.java.ai.langchain4j.entity.TeamMemberRelation;
import com.ithuangma.java.ai.langchain4j.entity.TeamProfile;
import com.ithuangma.java.ai.langchain4j.entity.User;
import dev.langchain4j.community.dashscope.spring.AutoConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named = "teamai.model.integration", matches = "true")
class TeamChatModelIntegrationTest {
    @Test
    void configuredTeamModelUsesSyntheticDatabaseFactsInsteadOfAnIncorrectHistoricalRoster() throws Exception {
        ResourcePropertySource properties = new ResourcePropertySource("team-model-properties",
                new FileSystemResource("src/main/resources/application.properties"));
        TeamService teams = mock(TeamService.class);
        when(teams.getTeamById(10L)).thenReturn(TeamProfile.builder().id(10L).name("合成验收队伍").accessLevel(0).build());
        when(teams.getTeamMembers(10L)).thenReturn(List.of(
                TeamMemberRelation.builder().teamId(10L).userId(8L).role("admin").build(),
                TeamMemberRelation.builder().teamId(10L).userId(9L).role("member").build()));
        User first = new User();
        first.setId(8L);
        first.setUsername("测试成员青禾");
        User second = new User();
        second.setId(9L);
        second.setUsername("测试成员远舟");
        UserService users = mock(UserService.class);
        when(users.listByIds(List.of(8L, 9L))).thenReturn(List.of(first, second));
        MongoTemplate mongo = mock(MongoTemplate.class);
        when(mongo.findById("10", ChatSession.class, "chat_sessions")).thenReturn(ChatSession.builder()
                .messages(List.of(
                        ChatMessage.builder().senderType("HUMAN").senderId("8").content("我们群里有几个人").build(),
                        ChatMessage.builder().senderType("AI").senderId("ai_assistant")
                                .content("有6人，成员包括合成错名甲、合成错名乙、合成错名丙、合成错名丁、合成错名戊和AI助手。").build())).build());
        new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().getPropertySources()
                        .addLast(properties))
                .withConfiguration(AutoConfigurations.of(AutoConfig.class))
                .withUserConfiguration(TeamChatAssistantConfig.class, TeamChatAssistant.class)
                .withBean(MongoTemplate.class, () -> mongo)
                .withBean(UserService.class, () -> users)
                .withBean(TeamService.class, () -> teams)
                .withPropertyValues(
                        "langchain4j.community.dashscope.chat-model.log-requests=false",
                        "langchain4j.community.dashscope.chat-model.log-responses=false",
                        "langchain4j.community.dashscope.chat-model.max-tokens=256",
                        "langchain4j.community.dashscope.chat-model.timeout=PT20S",
                        "langchain4j.community.dashscope.chat-model.max-retries=0")
                .run(context -> {
                    assertNull(context.getStartupFailure(), "Team model context must start");
                    assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
                        String reply;
                        try {
                            reply = context.getBean(TeamChatAssistant.class)
                                    .generateTeamReply("10", "8", "请依据本群最新实际资料，纠正前面的错误名单。"
                                            + "只输出JSON，字段为humanCount、aiCount、totalCount、members（所有真人成员的姓名数组），不要Markdown。");
                        } catch (Exception failure) {
                            if (failure instanceof ApiException apiFailure && apiFailure.getStatus() != null) {
                                String detail = String.valueOf(apiFailure.getStatus().getMessage());
                                for (String propertyName : properties.getPropertyNames()) {
                                    if (propertyName.endsWith("api-key")) {
                                        String apiKey = String.valueOf(properties.getProperty(propertyName));
                                        if (!apiKey.isBlank()) detail = detail.replace(apiKey, "[redacted]");
                                    }
                                }
                                fail("Configured team model request failed: HTTP " + apiFailure.getStatus().getStatusCode()
                                        + ", code=" + apiFailure.getStatus().getCode() + ", detail=" + detail);
                            }
                            fail("Configured team model request failed: " + failure.getClass().getSimpleName());
                            return;
                        }
                        assertNotNull(reply);
                        assertFalse(reply.isBlank(), "Model reply must not be empty");
                        assertFalse(reply.contains("合成错名"), reply);
                        var facts = new ObjectMapper().readTree(reply.strip());
                        assertEquals(2, facts.path("humanCount").asInt(), reply);
                        assertEquals(1, facts.path("aiCount").asInt(), reply);
                        assertEquals(3, facts.path("totalCount").asInt(), reply);
                        assertEquals(2, facts.path("members").size(), reply);
                        assertTrue(facts.path("members").toString().contains("测试成员青禾"), reply);
                        assertTrue(facts.path("members").toString().contains("测试成员远舟"), reply);
                    });
                });
    }
}

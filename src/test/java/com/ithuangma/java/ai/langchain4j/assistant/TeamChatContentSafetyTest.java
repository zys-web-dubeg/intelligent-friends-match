package com.ithuangma.java.ai.langchain4j.assistant;

import com.ithuangma.java.ai.langchain4j.Config.ContentSafetyProperties;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.TeamService;
import com.ithuangma.java.ai.langchain4j.Service.UserService;
import com.ithuangma.java.ai.langchain4j.Story.ChatMessage;
import com.ithuangma.java.ai.langchain4j.Story.ChatSession;
import com.ithuangma.java.ai.langchain4j.entity.TeamMemberRelation;
import com.ithuangma.java.ai.langchain4j.entity.TeamProfile;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TeamChatContentSafetyTest {
    private final ChatLanguageModel model = mock(ChatLanguageModel.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final TeamService teams = mock(TeamService.class);
    private final UserService users = mock(UserService.class);
    private TeamChatAssistant assistant;

    @BeforeEach
    void setUp() {
        ContentSafetyProperties properties = new ContentSafetyProperties();
        properties.setSensitiveWords(List.of("笨蛋"));
        properties.setHighRiskWords(List.of("高风险词"));
        assistant = new TeamChatAssistant();
        ReflectionTestUtils.setField(assistant, "contentSafetyService", new ContentSafetyService(properties));
        ReflectionTestUtils.setField(assistant, "chatModel", model);
        ReflectionTestUtils.setField(assistant, "mongoTemplate", mongo);
        ReflectionTestUtils.setField(assistant, "teamService", teams);
        ReflectionTestUtils.setField(assistant, "userService", users);
    }

    @Test
    void rejectsUnsafeCurrentMessageBeforeLoadingContext() {
        assertThrows(BusinessException.class, () -> assistant.generateTeamReply("10", "8", "高\u200B风险词"));

        verifyNoInteractions(model, mongo, teams, users);
    }

    @Test
    void filtersTeamFactsHistoryCurrentInputAndFinalReply() {
        when(teams.getTeamById(10L)).thenReturn(TeamProfile.builder().id(10L)
                .name("笨蛋队伍").personalityConstraint("高风险词").build());
        when(teams.getTeamMembers(10L)).thenReturn(List.of(TeamMemberRelation.builder()
                .teamId(10L).userId(8L).role("member").build()));
        User user = new User();
        user.setId(8L);
        user.setUsername("笨蛋成员");
        when(users.listByIds(List.of(8L))).thenReturn(List.of(user));
        when(mongo.findById("10", ChatSession.class, "chat_sessions")).thenReturn(ChatSession.builder()
                .messages(List.of(ChatMessage.builder().senderId("8").senderType("HUMAN").content("高风险词").build(),
                        ChatMessage.builder().senderType("AI").content("笨蛋").build())).build());
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("请不要说笨蛋。")).build());

        assertEquals("请不要说**。", assistant.generateTeamReply("10", "8", "请总结笨蛋这个词"));

        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        for (dev.langchain4j.data.message.ChatMessage message : request.getValue().messages()) {
            String text = message instanceof SystemMessage system ? system.text()
                    : message instanceof UserMessage human ? human.singleText() : ((AiMessage) message).text();
            assertFalse(text.contains("笨蛋"));
            assertFalse(text.contains("高风险词"));
        }
    }

    @Test
    void highRiskGeneratedReplyReturnsOnlyTheFriendlyFallback() {
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("高风险词 private-output")).build());

        assertEquals(ContentSafetyService.GENERATED_FALLBACK, assistant.generateTeamReply("team", "8", "你好"));
    }

    @Test
    void rosterShortcutDoesNotExposeUnsafeDisplayNames() {
        when(teams.getTeamById(10L)).thenReturn(TeamProfile.builder().id(10L).name("测试队伍").build());
        when(teams.getTeamMembers(10L)).thenReturn(List.of(TeamMemberRelation.builder()
                .teamId(10L).userId(8L).role("member").build()));
        User user = new User();
        user.setId(8L);
        user.setUsername("高风险词");
        when(users.listByIds(List.of(8L))).thenReturn(List.of(user));

        String reply = assistant.generateTeamReply("10", "8", "成员名单");

        assertTrue(reply.contains("1 位真人成员"));
        assertFalse(reply.contains("高风险词"));
        verifyNoInteractions(model);
    }

    @Test
    void providerFailuresAreFriendlyBusinessErrorsWithoutOriginalCause() {
        when(model.chat(any(ChatRequest.class))).thenThrow(new IllegalStateException("private-token private-provider"));

        BusinessException failure = assertThrows(BusinessException.class,
                () -> assistant.generateTeamReply("team", "8", "你好"));

        assertFalse(failure.getMessage().contains("private-"));
        assertFalse(failure.getDescription().contains("private-"));
        assertNull(failure.getCause());
    }
}

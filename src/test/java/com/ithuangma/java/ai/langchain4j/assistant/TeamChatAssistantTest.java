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
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TeamChatAssistantTest {
    @Test
    void sendsTheTeamSpecificModelNameInTheRequest() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = assistant(mongo, model);
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("已收到")).build());

        assertEquals("已收到", assistant.generateTeamReply("team", "8", "AI助手你好"));

        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        assertEquals("configured-team-model", request.getValue().parameters().modelName());
        assertEquals(2, request.getValue().messages().size());
        assertInstanceOf(SystemMessage.class, request.getValue().messages().get(0));
        assertEquals("用户8: AI助手你好", ((UserMessage) request.getValue().messages().get(1)).singleText());
    }

    @Test
    void buildsOneSystemPromptAndIncludesTheCurrentRequestOnlyOnce() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = assistant(mongo, model);
        when(mongo.findById("team", ChatSession.class, "chat_sessions")).thenReturn(ChatSession.builder()
                .messages(List.of(
                        ChatMessage.builder().senderId("9").senderType("HUMAN").content("周五讨论").build(),
                        ChatMessage.builder().senderId("8").senderType("HUMAN").content("AI助手安排计划").build()))
                .build());
        when(model.chat(any(ChatRequest.class))).thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("安排好了")).build());

        assertEquals("安排好了", assistant.generateTeamReply("team", "8", "AI助手安排计划"));

        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        List<dev.langchain4j.data.message.ChatMessage> prompt = request.getValue().messages();
        assertEquals(1, prompt.stream().filter(SystemMessage.class::isInstance).count());
        assertEquals(1, prompt.stream().filter(UserMessage.class::isInstance)
                .map(UserMessage.class::cast).filter(message -> message.singleText().contains("AI助手安排计划")).count());
        assertTrue(((UserMessage) prompt.get(prompt.size() - 1)).singleText().contains("8"));
    }

    @Test
    void currentRequestRemainsLastWhenOtherMembersHaveContinuedTalking() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = assistant(mongo, model);
        when(mongo.findById("team", ChatSession.class, "chat_sessions")).thenReturn(ChatSession.builder()
                .messages(List.of(
                        ChatMessage.builder().senderId("8").senderType("HUMAN").content("AI助手安排计划").build(),
                        ChatMessage.builder().senderId("9").senderType("HUMAN").content("我周五有空").build()))
                .build());
        when(model.chat(any(ChatRequest.class))).thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("安排好了")).build());

        assistant.generateTeamReply("team", "8", "AI助手安排计划");

        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        List<String> userMessages = request.getValue().messages().stream().filter(UserMessage.class::isInstance)
                .map(UserMessage.class::cast).map(UserMessage::singleText).toList();
        assertEquals(List.of("用户9: 我周五有空\n用户8: AI助手安排计划"), userMessages);
    }

    @Test
    void combinesConsecutiveMemberMessagesWithoutDroppingRepeatedContent() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = assistant(mongo, model);
        when(mongo.findById("team", ChatSession.class, "chat_sessions")).thenReturn(ChatSession.builder()
                .messages(List.of(
                        ChatMessage.builder().senderId("9").senderType("HUMAN").content("有人吗").build(),
                        ChatMessage.builder().senderId("9").senderType("HUMAN").content("有人吗").build(),
                        ChatMessage.builder().senderId("8").senderType("HUMAN").content("早上好").build(),
                        ChatMessage.builder().senderId("8").senderType("HUMAN").content("AI助手安排计划").build()))
                .build());
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("安排好了")).build());

        assistant.generateTeamReply("team", "8", "AI助手安排计划");

        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        var prompt = request.getValue().messages();
        assertEquals(2, prompt.size());
        assertInstanceOf(SystemMessage.class, prompt.get(0));
        assertEquals("用户9: 有人吗\n用户9: 有人吗\n用户8: 早上好\n用户8: AI助手安排计划",
                ((UserMessage) prompt.get(1)).singleText());
    }

    @Test
    void combinesConsecutiveAssistantRepliesIntoOneTurn() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = assistant(mongo, model);
        when(mongo.findById("team", ChatSession.class, "chat_sessions")).thenReturn(ChatSession.builder()
                .messages(List.of(
                        ChatMessage.builder().senderId("8").senderType("HUMAN").content("安排周五讨论").build(),
                        ChatMessage.builder().senderId("ai_assistant").senderType("AI").content("建议周五晚上讨论").build(),
                        ChatMessage.builder().senderId("ai_assistant").senderType("AI").content("请提前准备讨论材料").build()))
                .build());
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("按任务分工")).build());

        assistant.generateTeamReply("team", "8", "那具体怎么分工");

        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        var prompt = request.getValue().messages();
        assertEquals(4, prompt.size());
        assertInstanceOf(SystemMessage.class, prompt.get(0));
        assertEquals("用户8: 安排周五讨论", ((UserMessage) prompt.get(1)).singleText());
        assertEquals("建议周五晚上讨论\n\n请提前准备讨论材料", ((AiMessage) prompt.get(2)).text());
        assertEquals("用户8: 那具体怎么分工", ((UserMessage) prompt.get(3)).singleText());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 8})
    void preservesLeadingAssistantRepliesAsQuotedHistory(int followingMemberMessages) {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = assistant(mongo, model);
        List<ChatMessage> history = new ArrayList<>();
        if (followingMemberMessages > 0) {
            history.add(ChatMessage.builder().senderId("8").senderType("HUMAN").content("窗口外的旧提问").build());
        }
        history.add(ChatMessage.builder().senderId("ai_assistant").senderType("AI").content("建议周五晚上讨论").build());
        history.add(ChatMessage.builder().senderId("ai_assistant").senderType("AI").content("请提前准备讨论材料").build());
        for (int index = 0; index < followingMemberMessages; index++) {
            history.add(ChatMessage.builder().senderId("9").senderType("HUMAN").content("成员讨论" + index).build());
        }
        when(mongo.findById("team", ChatSession.class, "chat_sessions"))
                .thenReturn(ChatSession.builder().messages(history).build());
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("按任务分工")).build());

        assistant.generateTeamReply("team", "8", "那具体怎么分工");

        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        var prompt = request.getValue().messages();
        assertEquals(2, prompt.size());
        assertInstanceOf(SystemMessage.class, prompt.get(0));
        String expected = "【群聊历史中的AI回复，对应提问已不在最近记录中，仅供参考】\n" +
                "建议周五晚上讨论\n\n请提前准备讨论材料\n\n【成员发言】\n";
        for (int index = 0; index < followingMemberMessages; index++) {
            expected += "用户9: 成员讨论" + index + "\n";
        }
        expected += "用户8: 那具体怎么分工";
        assertEquals(expected, ((UserMessage) prompt.get(1)).singleText());
    }

    @Test
    void followUpWithoutPrefixIncludesThePreviousQuestionAndAssistantAnswer() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = assistant(mongo, model);
        when(mongo.findById("team", ChatSession.class, "chat_sessions")).thenReturn(ChatSession.builder()
                .messages(List.of(
                        ChatMessage.builder().senderId("8").senderType("HUMAN").content("@AI 安排周五讨论").build(),
                        ChatMessage.builder().senderId("ai_assistant").senderType("AI").content("建议周五晚上讨论").build(),
                        ChatMessage.builder().senderId("8").senderType("HUMAN").content("那具体怎么分工").build()))
                .build());
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("按任务分工")).build());

        assertEquals("按任务分工", assistant.generateTeamReply("team", "8", "那具体怎么分工"));

        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        var prompt = request.getValue().messages();
        assertEquals(4, prompt.size());
        assertTrue(((UserMessage) prompt.get(1)).singleText().contains("@AI 安排周五讨论"));
        assertEquals("建议周五晚上讨论", ((AiMessage) prompt.get(2)).text());
        assertTrue(((UserMessage) prompt.get(3)).singleText().endsWith("那具体怎么分工"));
    }

    private TeamChatAssistant assistant(MongoTemplate mongo, ChatLanguageModel model) {
        TeamChatAssistant assistant = new TeamChatAssistant();
        ReflectionTestUtils.setField(assistant, "contentSafetyService",
                new ContentSafetyService(new ContentSafetyProperties()));
        ReflectionTestUtils.setField(assistant, "mongoTemplate", mongo);
        ReflectionTestUtils.setField(assistant, "chatModel", model);
        ReflectionTestUtils.setField(assistant, "modelName", "configured-team-model");
        ReflectionTestUtils.setField(assistant, "userService", mock(UserService.class));
        ReflectionTestUtils.setField(assistant, "teamService", mock(TeamService.class));
        return assistant;
    }

    @Test
    void suppliesLiveTeamFactsWithOnlyDisplayNamesAndRolesToTheModel() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamService teams = mock(TeamService.class);
        UserService users = mock(UserService.class);
        TeamChatAssistant assistant = teamAssistant(mongo, model, teams, users);
        User member = user(8L, "成员甲");
        member.setPassword("private-password");
        member.setPhone("private-phone");
        member.setEmail("private-email");
        when(users.listByIds(List.of(8L, 9L))).thenReturn(List.of(member, user(9L, "成员乙")));
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("建议先确认各自擅长的方向")).build());

        assistant.generateTeamReply("10", "8", "结合我们队伍的实际情况给出协作建议");

        ArgumentCaptor<ChatRequest> request = ArgumentCaptor.forClass(ChatRequest.class);
        verify(model).chat(request.capture());
        String system = ((SystemMessage) request.getValue().messages().get(0)).text();
        assertTrue(system.contains("合成测试队伍"));
        assertTrue(system.contains("成员甲"));
        assertTrue(system.contains("成员乙"));
        assertTrue(system.contains("管理员"));
        assertTrue(system.contains("真人成员数\":2"));
        assertTrue(system.contains("页面成员列表总数\":3"));
        assertTrue(system.contains("优先于聊天历史"));
        assertFalse(system.contains("private-password"));
        assertFalse(system.contains("private-phone"));
        assertFalse(system.contains("private-email"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"我们群里有几个人", "@AI助手，我们队伍一共有多少成员？",
            "AI助手，群成员名单", "那都有谁？", "请问当前队伍有哪些人"})
    void memberQuestionsReturnDatabaseFactsWithoutRelyingOnModelGeneration(String question) {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = teamAssistant(mongo, model, mock(TeamService.class), mock(UserService.class));
        when(mongo.findById("10", ChatSession.class, "chat_sessions")).thenReturn(ChatSession.builder()
                .messages(List.of(ChatMessage.builder().senderType("AI")
                        .content("群里有6人：虚构成员甲、虚构成员乙。").build())).build());

        String reply = assistant.generateTeamReply("10", "8", question);

        assertTrue(reply.contains("2 位真人成员"), reply);
        assertTrue(reply.contains("1 位 AI助手"), reply);
        assertTrue(reply.contains("共 3 位"), reply);
        assertTrue(reply.contains("成员甲"), reply);
        assertTrue(reply.contains("成员乙"), reply);
        assertFalse(reply.contains("虚构成员"));
        verifyNoInteractions(model);
    }

    @Test
    void refreshesMembersForEveryFollowUpAndKeepsTeamsSeparate() {
        TeamService teams = mock(TeamService.class);
        UserService users = mock(UserService.class);
        TeamChatAssistant assistant = teamAssistant(mock(MongoTemplate.class), mock(ChatLanguageModel.class), teams, users);
        when(teams.getTeamMembers(10L)).thenReturn(List.of(relation(10L, 8L, "admin")))
                .thenReturn(List.of(relation(10L, 8L, "admin"), relation(10L, 12L, "member")));
        when(users.listByIds(List.of(8L, 12L))).thenReturn(List.of(user(8L, "成员甲"), user(12L, "新成员")));
        when(teams.getTeamById(20L)).thenReturn(TeamProfile.builder().id(20L).name("另一队伍").build());
        when(teams.getTeamMembers(20L)).thenReturn(List.of(relation(20L, 13L, "member")));
        when(users.listByIds(List.of(13L))).thenReturn(List.of(user(13L, "另一队成员")));

        assertTrue(assistant.generateTeamReply("10", "8", "我们群里有几个人").contains("1 位真人成员"));
        String followUp = assistant.generateTeamReply("10", "8", "那都有谁");
        assertTrue(followUp.contains("2 位真人成员"));
        assertTrue(followUp.contains("新成员"));
        assertFalse(followUp.contains("成员乙"));
        String otherTeam = assistant.generateTeamReply("20", "13", "群成员名单");
        assertTrue(otherTeam.contains("另一队成员"));
        assertFalse(otherTeam.contains("成员甲"));
        verify(teams, times(2)).getTeamMembers(10L);
    }

    @Test
    void doesNotReportZeroOrInventMembersWhenTheDatabaseIsUnavailable() {
        TeamService teams = mock(TeamService.class);
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = teamAssistant(mock(MongoTemplate.class), model, teams, mock(UserService.class));
        when(teams.getTeamMembers(10L)).thenThrow(new IllegalStateException("database unavailable"));

        String reply = assistant.generateTeamReply("10", "8", "我们群里有几个人");

        assertTrue(reply.contains("无法确认"), reply);
        assertFalse(reply.contains("0 位"));
        assertFalse(reply.contains("成员甲"));
        verifyNoInteractions(model);
    }

    @Test
    void missingDisplayNamesUseTheSameUserIdFallbackAsTheMemberList() {
        TeamService teams = mock(TeamService.class);
        UserService users = mock(UserService.class);
        TeamChatAssistant assistant = teamAssistant(mock(MongoTemplate.class), mock(ChatLanguageModel.class), teams, users);
        when(users.listByIds(List.of(8L, 9L))).thenReturn(List.of(user(8L, "成员甲")));

        String reply = assistant.generateTeamReply("10", "8", "成员名单");

        assertTrue(reply.contains("用户9"));
        assertTrue(reply.contains("姓名暂不可用"));
        assertTrue(reply.contains("2 位真人成员"));
    }

    @Test
    void codeQuestionsAboutMemberCountsStillReachTheModelWithGroundedContext() {
        ChatLanguageModel model = mock(ChatLanguageModel.class);
        TeamChatAssistant assistant = teamAssistant(mock(MongoTemplate.class), model, mock(TeamService.class), mock(UserService.class));
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("可以使用COUNT查询")).build());

        assertEquals("可以使用COUNT查询", assistant.generateTeamReply("10", "8", "请写一条查询我们群里有多少人的SQL"));

        verify(model).chat(any(ChatRequest.class));
    }

    private TeamChatAssistant teamAssistant(MongoTemplate mongo, ChatLanguageModel model, TeamService teams, UserService users) {
        TeamChatAssistant assistant = assistant(mongo, model);
        when(model.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("群里有6人：虚构成员甲、虚构成员乙。")).build());
        when(teams.getTeamById(10L)).thenReturn(TeamProfile.builder().id(10L).name("合成测试队伍")
                .accessLevel(0).personalityConstraint("互助学习").build());
        when(teams.getTeamMembers(10L)).thenReturn(List.of(relation(10L, 8L, "admin"), relation(10L, 9L, "member")));
        when(users.listByIds(List.of(8L))).thenReturn(List.of(user(8L, "成员甲")));
        when(users.listByIds(List.of(8L, 9L))).thenReturn(List.of(user(8L, "成员甲"), user(9L, "成员乙")));
        ReflectionTestUtils.setField(assistant, "teamService", teams);
        ReflectionTestUtils.setField(assistant, "userService", users);
        return assistant;
    }

    private TeamMemberRelation relation(Long teamId, Long userId, String role) {
        return TeamMemberRelation.builder().teamId(teamId).userId(userId).role(role).build();
    }

    private User user(Long userId, String username) {
        User user = new User();
        user.setId(userId);
        user.setUsername(username);
        return user;
    }
}

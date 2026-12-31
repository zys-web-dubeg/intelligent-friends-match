package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.Story.ChatSession;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.TeamMemberRelationMapper;
import com.mongodb.client.result.DeleteResult;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ChatHistoryAuthorizationTest {
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final TeamMemberRelationMapper members = mock(TeamMemberRelationMapper.class);
    private final TeamCollaborationAccess access = mock(TeamCollaborationAccess.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ChatHistoryController controller = new ChatHistoryController();
        ReflectionTestUtils.setField(controller, "mongoTemplate", mongo);
        ReflectionTestUtils.setField(controller, "teamMemberRelationMapper", members);
        ReflectionTestUtils.setField(controller, "teamAccess", access);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void rejectsAnotherUsersAiHistoryBeforeReadingStorage() throws Exception {
        mockMvc.perform(get("/api/v1/chat-history/user/9/ai/learning").requestAttr("userId", 8L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.data").isEmpty());

        verifyNoInteractions(mongo, members, access);
    }

    @Test
    void rejectsAnotherUsersStatsBeforeReadingStorage() throws Exception {
        mockMvc.perform(get("/api/v1/chat-history/user/9/stats").requestAttr("userId", 8L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.data").isEmpty());

        verifyNoInteractions(mongo, members, access);
    }

    @Test
    void ownerCanReadOnlyTheirRequestedAiHistory() throws Exception {
        when(mongo.find(any(Query.class), eq(ChatSession.class), eq("chat_sessions"))).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/chat-history/user/8/ai/learning").requestAttr("userId", 8L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(query.capture(), eq(ChatSession.class), eq("chat_sessions"));
        assertEquals("8", query.getValue().getQueryObject().get("userId"));
        assertEquals("learning", query.getValue().getQueryObject().get("aiId"));
        verifyNoMoreInteractions(mongo);
        verifyNoInteractions(members, access);
    }

    @Test
    void ownerCanReadTheirStats() throws Exception {
        when(members.selectCount(any())).thenReturn(0L);
        when(members.selectList(any())).thenReturn(List.of());
        when(mongo.find(any(Query.class), eq(ChatSession.class), eq("chat_sessions"))).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/chat-history/user/8/stats").requestAttr("userId", 8L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.teamCount").value(0))
                .andExpect(jsonPath("$.data.messageCount").value(0));
    }

    @Test
    void rejectsNonmemberTeamHistoryBeforeReadingStorage() throws Exception {
        when(access.requireMember(6403L, 8L)).thenThrow(
                new BusinessException(ErrorCode.NO_AUTH, "仅队伍成员可以使用协作功能"));

        mockMvc.perform(get("/api/v1/chat-history/team/6403").requestAttr("userId", 8L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ErrorCode.NO_AUTH.getCode()))
                .andExpect(jsonPath("$.data").isEmpty());

        verify(access).requireMember(6403L, 8L);
        verifyNoMoreInteractions(access);
        verifyNoInteractions(mongo, members);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 30, 3650})
    void cleanupTargetsOnlyExpiredPersonalAiHistory(int retentionDays) throws Exception {
        when(mongo.remove(any(Query.class), eq("chat_sessions"))).thenReturn(DeleteResult.acknowledged(2L));
        long earliestCutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays);

        mockMvc.perform(delete("/api/v1/chat-history/cleanup").requestAttr("userId", 8L)
                        .param("retentionDays", Integer.toString(retentionDays)).param("userId", "9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").value("清理了 2 条过期聊天记录"));

        long latestCutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays);
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).remove(query.capture(), eq("chat_sessions"));
        Document criteria = query.getValue().getQueryObject();
        assertEquals(Set.of("lastActiveTime", "userId", "aiId", "teamId"), criteria.keySet());
        assertEquals("8", criteria.get("userId"));
        Document aiCriteria = (Document) criteria.get("aiId");
        assertEquals(Boolean.TRUE, aiCriteria.get("$exists"));
        assertTrue(aiCriteria.containsKey("$ne"));
        assertNull(aiCriteria.get("$ne"));
        assertNull(criteria.get("teamId"));
        Document timeCriteria = (Document) criteria.get("lastActiveTime");
        Date cutoff = timeCriteria.getDate("$lt");
        assertNotNull(cutoff);
        assertTrue(cutoff.getTime() >= earliestCutoff);
        assertTrue(cutoff.getTime() <= latestCutoff);
        verifyNoMoreInteractions(mongo);
        verifyNoInteractions(members, access);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "3651", "2147483647", "2147483648", "", "abc", "1.5"})
    void invalidRetentionDaysNeverAccessStorage(String retentionDays) throws Exception {
        mockMvc.perform(delete("/api/v1/chat-history/cleanup").requestAttr("userId", 8L)
                        .param("retentionDays", retentionDays))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));

        verifyNoInteractions(mongo, members, access);
    }

    @Test
    void missingIdentityCannotBeReplacedWithQueryParameters() throws Exception {
        mockMvc.perform(get("/api/v1/chat-history/user/8/ai/learning").param("userId", "8"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/chat-history/user/8/stats").param("userId", "8"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/chat-history/team/6403").param("userId", "8"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/v1/chat-history/cleanup").param("retentionDays", "30")
                        .param("userId", "8"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(mongo, members, access);
    }
}

package com.ithuangma.java.ai.langchain4j.Service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.BlockRequest;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.Privacy;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.ReportRequest;
import com.ithuangma.java.ai.langchain4j.entity.PairRelation;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.entity.UserBlock;
import com.ithuangma.java.ai.langchain4j.entity.UserPrivacySetting;
import com.ithuangma.java.ai.langchain4j.entity.UserReport;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.PairRelationMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserBlockMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserPrivacySettingMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserReportMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserSafetyServiceTest {
    private UserBlockMapper blocks;
    private UserReportMapper reports;
    private UserPrivacySettingMapper settings;
    private UserMapper users;
    private PairRelationMapper relations;
    private AccountSecurityService accounts;
    private UserSafetyService safety;

    @BeforeEach
    void setUp() {
        blocks = mock(UserBlockMapper.class);
        reports = mock(UserReportMapper.class);
        settings = mock(UserPrivacySettingMapper.class);
        users = mock(UserMapper.class);
        relations = mock(PairRelationMapper.class);
        accounts = mock(AccountSecurityService.class);
        safety = new UserSafetyService(blocks, reports, settings, users, relations, accounts);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @SuppressWarnings("unchecked")
    void blocksInEitherDirectionDenyInteractionWithoutExposingTheOtherDirection(boolean blockedByMe) {
        when(users.selectCount(any())).thenReturn(1L);
        when(accounts.isActive(9L)).thenReturn(true);
        when(blocks.selectCount(any())).thenAnswer(invocation -> {
            QueryWrapper<UserBlock> query = invocation.getArgument(0);
            return query.getSqlSegment().contains(" OR ") || blockedByMe ? 1L : 0L;
        });

        var relationship = safety.relationship(8L, 9L);

        assertEquals(blockedByMe, relationship.blockedByMe());
        assertFalse(relationship.interactionAllowed());
        assertFalse(relationship.canMatch());
        assertFalse(relationship.canTeamInvite());
        assertTrue(relationship.targetActive());
        BusinessException failure = assertThrows(BusinessException.class, () -> safety.requireInteraction(8L, 9L));
        assertEquals(ErrorCode.FORBIDDEN.getCode(), failure.getCode());
        assertEquals("当前无法与该用户互动", failure.getMessage());

        ArgumentCaptor<QueryWrapper<UserBlock>> queries = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(blocks, times(3)).selectCount(queries.capture());
        assertTrue(boundSql(queries.getAllValues().get(0)).contains("user_id = 8 AND blocked_user_id = 9"));
        assertFalse(boundSql(queries.getAllValues().get(0)).contains(" OR "));
        for (QueryWrapper<UserBlock> query : queries.getAllValues().subList(1, 3)) {
            String conditions = boundSql(query);
            assertTrue(conditions.contains("user_id = 8 AND blocked_user_id = 9"));
            assertTrue(conditions.contains(" OR user_id = 9 AND blocked_user_id = 8"));
        }
    }

    @Test
    void inactiveTargetsRemainVisibleInRelationshipFlagsWithoutAllowingInteraction() {
        when(users.selectCount(any())).thenReturn(1L);
        when(blocks.selectCount(any())).thenReturn(1L);
        when(accounts.isActive(9L)).thenReturn(false);

        var relationship = safety.relationship(8L, 9L);

        assertTrue(relationship.blockedByMe());
        assertFalse(relationship.targetActive());
        assertFalse(relationship.interactionAllowed());
        assertFalse(relationship.canMatch());
        assertFalse(relationship.canTeamInvite());
    }

    @Test
    @SuppressWarnings("unchecked")
    void recommendationsExcludeBothBlockDirectionsInactiveUsersAndStrangerOptOutsInOriginalOrder() {
        when(blocks.selectList(any())).thenReturn(List.of(block(8L, 10L), block(11L, 8L)));
        when(users.selectList(any())).thenReturn(List.of(user(12L), user(15L), user(16L)));
        when(settings.selectList(any())).thenReturn(List.of(privacySetting(12L, false)));

        List<Long> eligible = safety.eligibleRecommendationIds(8L,
                Arrays.asList(8L, null, 0L, -1L, 10L, 11L, 13L, 14L, 12L, 16L, 15L, 16L));

        assertEquals(List.of(16L, 15L), eligible);
        verify(accounts).requireActive(8L);
        ArgumentCaptor<QueryWrapper<UserBlock>> blockQuery = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(blocks).selectList(blockQuery.capture());
        assertTrue(boundSql(blockQuery.getValue()).contains("user_id = 8 OR blocked_user_id = 8"));

        ArgumentCaptor<QueryWrapper<User>> activeQuery = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(users).selectList(activeQuery.capture());
        assertEquals("id", activeQuery.getValue().getSqlSelect());
        assertTrue(boundSql(activeQuery.getValue()).contains("account_status = active"));
        assertEquals(Set.of(12L, 13L, 14L, 15L, 16L, "active"),
                new HashSet<>(activeQuery.getValue().getParamNameValuePairs().values()));

        ArgumentCaptor<QueryWrapper<UserPrivacySetting>> privacyQuery = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(settings).selectList(privacyQuery.capture());
        assertTrue(boundSql(privacyQuery.getValue()).contains("allow_stranger_match = false"));
        assertEquals(Set.of(12L, 13L, 14L, 15L, 16L, false),
                new HashSet<>(privacyQuery.getValue().getParamNameValuePairs().values()));
        verifyNoInteractions(relations);
    }

    @Test
    void recommendationsWithNoRemainingCandidatesAvoidFurtherLookups() {
        when(blocks.selectList(any())).thenReturn(List.of(block(8L, 9L), block(10L, 8L)));

        assertEquals(List.of(), safety.eligibleRecommendationIds(8L, Arrays.asList(null, 0L, -1L, 8L, 9L, 10L)));

        verify(accounts).requireActive(8L);
        verifyNoInteractions(users, settings, relations);
    }

    @Test
    @SuppressWarnings("unchecked")
    void unblockDeletesOnlyTheCallersDirectionEvenWhenTheTargetIsInactive() {
        User inactiveTarget = user(9L);
        inactiveTarget.setAccountStatus("deactivated");
        when(users.selectOne(any())).thenReturn(user(8L), inactiveTarget);

        safety.unblock(8L, 9L);

        ArgumentCaptor<QueryWrapper<UserBlock>> deletion = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(blocks).delete(deletion.capture());
        String conditions = boundSql(deletion.getValue());
        assertTrue(conditions.contains("user_id = 8 AND blocked_user_id = 9"));
        assertFalse(conditions.contains(" OR "));
        assertFalse(conditions.contains("user_id = 9 AND blocked_user_id = 8"));
        verify(accounts).requireActive(8L);
        verifyNoMoreInteractions(accounts);
        verifyNoInteractions(relations, reports, settings);
    }

    @Test
    void repeatedBlockWritesOnceAndNeverUpdatesPairRelations() {
        when(users.selectOne(any())).thenReturn(user(8L), user(9L));
        when(blocks.selectCount(any())).thenReturn(0L, 1L);
        when(blocks.insert(any(UserBlock.class))).thenReturn(1);

        safety.block(8L, new BlockRequest(9L, "  不希望继续互动  "));
        safety.block(8L, new BlockRequest(9L, "重复拉黑"));

        ArgumentCaptor<UserBlock> created = ArgumentCaptor.forClass(UserBlock.class);
        verify(blocks).insert(created.capture());
        assertEquals(8L, created.getValue().getUserId());
        assertEquals(9L, created.getValue().getBlockedUserId());
        assertEquals("不希望继续互动", created.getValue().getReason());
        assertNotNull(created.getValue().getCreateTime());
        verifyNoInteractions(relations, reports, settings);
    }

    @ParameterizedTest
    @ValueSource(strings = {"profile", "harassment", "false_info", "advertising", "other"})
    @SuppressWarnings("unchecked")
    void validReportsForInactiveTargetsReturnPendingReceiptsWithoutChangingRelationships(String reportType) {
        when(users.selectCount(any())).thenReturn(1L);
        when(reports.insert(any(UserReport.class))).thenAnswer(invocation -> {
            UserReport report = invocation.getArgument(0);
            report.setId(55L);
            return 1;
        });

        var receipt = safety.report(8L, new ReportRequest(9L, reportType, "  请核实相关资料  "));

        assertEquals(55L, receipt.id());
        assertEquals("pending", receipt.status());
        ArgumentCaptor<UserReport> created = ArgumentCaptor.forClass(UserReport.class);
        verify(reports).insert(created.capture());
        assertEquals(8L, created.getValue().getReporterId());
        assertEquals(9L, created.getValue().getReportedUserId());
        assertEquals(reportType, created.getValue().getReportType());
        assertEquals("请核实相关资料", created.getValue().getDescription());
        assertEquals("pending", created.getValue().getStatus());
        assertNotNull(created.getValue().getCreateTime());
        assertEquals(created.getValue().getCreateTime(), created.getValue().getUpdateTime());
        ArgumentCaptor<QueryWrapper<User>> targetQuery = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(users).selectCount(targetQuery.capture());
        assertTrue(boundSql(targetQuery.getValue()).contains("id = 9"));
        assertFalse(boundSql(targetQuery.getValue()).contains("account_status"));
        verify(accounts).requireActive(8L);
        verifyNoMoreInteractions(accounts);
        verifyNoInteractions(blocks, relations, settings);
    }

    @Test
    void invalidReportsAreRejectedBeforeAnyReportIsSaved() {
        when(users.selectCount(any())).thenReturn(1L);
        List<ReportRequest> invalid = Arrays.asList(
                null,
                new ReportRequest(null, "profile", "说明"),
                new ReportRequest(0L, "profile", "说明"),
                new ReportRequest(-1L, "profile", "说明"),
                new ReportRequest(8L, "profile", "说明"),
                new ReportRequest(9L, null, "说明"),
                new ReportRequest(9L, "spam", "说明"),
                new ReportRequest(9L, "profile", null),
                new ReportRequest(9L, "profile", ""),
                new ReportRequest(9L, "profile", " \n\t "),
                new ReportRequest(9L, "profile", "字".repeat(1001)));

        for (ReportRequest request : invalid) {
            BusinessException failure = assertThrows(BusinessException.class, () -> safety.report(8L, request));
            assertEquals(ErrorCode.PARAMS_ERROR.getCode(), failure.getCode());
        }

        verifyNoInteractions(reports, blocks, settings, relations);
    }

    @Test
    void reportsRejectMissingTargetsWithoutSaving() {
        when(users.selectCount(any())).thenReturn(0L);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> safety.report(8L, new ReportRequest(99L, "profile", "说明")));

        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), failure.getCode());
        verifyNoInteractions(reports, blocks, settings, relations);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 1000})
    void reportDescriptionLengthBoundariesAreAccepted(int length) {
        when(users.selectCount(any())).thenReturn(1L);
        when(reports.insert(any(UserReport.class))).thenReturn(1);

        assertEquals("pending", safety.report(8L, new ReportRequest(9L, "other", "字".repeat(length))).status());

        ArgumentCaptor<UserReport> created = ArgumentCaptor.forClass(UserReport.class);
        verify(reports).insert(created.capture());
        assertEquals(length, created.getValue().getDescription().length());
    }

    @Test
    void privacyRefusesEnablingPrivateMessagesWithoutWritingSettings() {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> safety.updatePrivacy(8L, new Privacy(true, true, true, true, true)));

        assertEquals(ErrorCode.PARAMS_ERROR.getCode(), failure.getCode());
        assertTrue(failure.getMessage().contains("尚未开放"));
        verify(accounts).requireActive(8L);
        verifyNoInteractions(users, settings, blocks, reports, relations);
    }

    @Test
    void privacyRequiresEveryBooleanBeforeWritingSettings() {
        List<Privacy> incomplete = Arrays.asList(
                null,
                new Privacy(null, true, true, false, true),
                new Privacy(true, null, true, false, true),
                new Privacy(true, true, null, false, true),
                new Privacy(true, true, true, null, true),
                new Privacy(true, true, true, false, null));

        for (Privacy request : incomplete) {
            BusinessException failure = assertThrows(BusinessException.class, () -> safety.updatePrivacy(8L, request));
            assertEquals(ErrorCode.PARAMS_ERROR.getCode(), failure.getCode());
        }

        verifyNoInteractions(users, settings, blocks, reports, relations);
    }

    @Test
    void requireMatchDeniesInactiveTargetsBeforeReadingPrivacy() {
        when(accounts.isActive(9L)).thenReturn(false);

        BusinessException failure = assertThrows(BusinessException.class, () -> safety.requireMatch(8L, 9L));

        assertEquals(ErrorCode.FORBIDDEN.getCode(), failure.getCode());
        verifyNoInteractions(blocks, settings, relations);
    }

    @Test
    void requireMatchDeniesBlockedTargetsBeforeReadingPrivacy() {
        when(accounts.isActive(9L)).thenReturn(true);
        when(blocks.selectCount(any())).thenReturn(1L);

        BusinessException failure = assertThrows(BusinessException.class, () -> safety.requireMatch(8L, 9L));

        assertEquals(ErrorCode.FORBIDDEN.getCode(), failure.getCode());
        verifyNoInteractions(settings, relations);
    }

    @Test
    @SuppressWarnings("unchecked")
    void requireMatchDeniesStrangersWhoHaveDisabledMatching() {
        when(accounts.isActive(9L)).thenReturn(true);
        when(settings.selectOne(any())).thenReturn(privacySetting(9L, false));
        when(relations.selectCount(any())).thenReturn(0L);

        BusinessException failure = assertThrows(BusinessException.class, () -> safety.requireMatch(8L, 9L));

        assertEquals(ErrorCode.FORBIDDEN.getCode(), failure.getCode());
        assertEquals("对方暂不接受陌生人匹配请求", failure.getMessage());
        ArgumentCaptor<QueryWrapper<PairRelation>> relationQuery = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(relations).selectCount(relationQuery.capture());
        String conditions = boundSql(relationQuery.getValue());
        assertTrue(conditions.contains("status IN (accepted)"));
        assertTrue(conditions.contains("from_user_id = 8 AND to_user_id = 9"));
        assertTrue(conditions.contains(" OR from_user_id = 9 AND to_user_id = 8"));
    }

    @Test
    void requireMatchAllowsExistingAcceptedRelationshipsWhenStrangerMatchingIsDisabled() {
        when(accounts.isActive(9L)).thenReturn(true);
        when(settings.selectOne(any())).thenReturn(privacySetting(9L, false));
        when(relations.selectCount(any())).thenReturn(1L);

        assertDoesNotThrow(() -> safety.requireMatch(8L, 9L));
    }

    @Test
    void requireMatchAllowsUnblockedActiveStrangersWithDefaultPrivacy() {
        when(accounts.isActive(9L)).thenReturn(true);

        assertDoesNotThrow(() -> safety.requireMatch(8L, 9L));

        verifyNoInteractions(relations);
    }

    private User user(Long userId) {
        User user = new User();
        user.setId(userId);
        return user;
    }

    private UserBlock block(Long userId, Long targetUserId) {
        UserBlock block = new UserBlock();
        block.setUserId(userId);
        block.setBlockedUserId(targetUserId);
        return block;
    }

    private UserPrivacySetting privacySetting(Long userId, boolean allowStrangerMatch) {
        UserPrivacySetting setting = new UserPrivacySetting();
        setting.setUserId(userId);
        setting.setAllowStrangerMatch(allowStrangerMatch);
        return setting;
    }

    private String boundSql(QueryWrapper<?> query) {
        String sql = query.getSqlSegment();
        for (var parameter : query.getParamNameValuePairs().entrySet()) {
            sql = sql.replace("#{ew.paramNameValuePairs." + parameter.getKey() + "}", String.valueOf(parameter.getValue()));
        }
        return sql;
    }
}

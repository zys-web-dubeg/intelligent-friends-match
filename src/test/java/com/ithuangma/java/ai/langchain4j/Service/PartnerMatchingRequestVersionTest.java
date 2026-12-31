package com.ithuangma.java.ai.langchain4j.Service;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ithuangma.java.ai.langchain4j.Service.Impl.PartnerMatchingServiceImpl;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.PairRelation;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.PairRelationMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PartnerMatchingRequestVersionTest {
    private PartnerMatchingService service;
    private PairRelationMapper pairRelationMapper;
    private UserMapper userMapper;
    private NotificationService notifications;
    private UserSafetyService safety;
    private ContentSafetyService contentSafety;
    private PairRelation relation;

    @BeforeEach
    void setUp() {
        pairRelationMapper = mock(PairRelationMapper.class);
        userMapper = mock(UserMapper.class);
        notifications = mock(NotificationService.class);
        safety = mock(UserSafetyService.class);
        contentSafety = mock(ContentSafetyService.class);
        service = new PartnerMatchingServiceImpl();
        ReflectionTestUtils.setField(service, "pairRelationMapper", pairRelationMapper);
        ReflectionTestUtils.setField(service, "userMapper", userMapper);
        ReflectionTestUtils.setField(service, "notificationService", notifications);
        ReflectionTestUtils.setField(service, "userSafetyService", safety);
        ReflectionTestUtils.setField(service, "contentSafetyService", contentSafety);
        when(contentSafety.filter(any(), anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        relation = request("pending", 1L);
        when(pairRelationMapper.selectById(10L)).thenReturn(relation);
        when(pairRelationMapper.selectOne(any())).thenReturn(relation);
        when(pairRelationMapper.selectList(any())).thenReturn(List.of(relation));
        when(pairRelationMapper.update(isNull(PairRelation.class), any(UpdateWrapper.class))).thenReturn(1);
        when(userMapper.selectOne(any())).thenReturn(new User());
    }

    @Test
    void newRequestsStartAtVersionOne() {
        when(pairRelationMapper.selectList(any())).thenReturn(List.of());
        when(pairRelationMapper.insert(any(PairRelation.class))).thenAnswer(invocation -> {
            PairRelation inserted = invocation.getArgument(0);
            inserted.setId(11L);
            return 1;
        });

        PairRelation created = service.sendRequest(1L, 2L, "你好");

        assertEquals(1L, created.getRequestVersion());
        verify(pairRelationMapper).insert(created);
        verify(notifications).createNotification(eq(2L), eq(NotificationService.MATCH_REQUEST),
                anyString(), anyString(), eq("match_request"), eq(11L));
    }

    @Test
    void blockedOrPrivateTargetsCannotReceiveARequestOrNotification() {
        doThrow(new BusinessException("当前无法匹配", ErrorCode.FORBIDDEN.getCode(), ""))
                .when(safety).requireMatch(1L, 2L);

        assertCode(ErrorCode.FORBIDDEN, () -> service.sendRequest(1L, 2L, "你好"));

        verify(pairRelationMapper, never()).insert(any(PairRelation.class));
        verify(pairRelationMapper, never()).update(isNull(PairRelation.class), any(UpdateWrapper.class));
        verifyNoInteractions(notifications);
    }

    @Test
    void blockingAfterARequestPreventsItsAcceptanceWithoutDeletingHistory() {
        doThrow(new BusinessException("当前无法匹配", ErrorCode.FORBIDDEN.getCode(), ""))
                .when(safety).requireMatch(1L, 2L);

        assertCode(ErrorCode.FORBIDDEN, () -> service.acceptRequest(10L, 2L));

        assertEquals("pending", relation.getStatus());
        verify(pairRelationMapper, never()).update(isNull(PairRelation.class), any(UpdateWrapper.class));
        verifyNoInteractions(notifications);
    }

    @Test
    void filteredRequestNotesArePersistedInsteadOfRawContent() {
        relation.setStatus("rejected");
        when(contentSafety.filter("原始内容", "matching-request")).thenReturn("替换内容");

        PairRelation resent = service.sendRequest(1L, 2L, "原始内容");

        assertEquals("替换内容", resent.getMessage());
        assertTrue(capturedUpdate().getParamNameValuePairs().containsValue("替换内容"));
    }

    @Test
    void resendingARejectedRequestKeepsItsIdAndUpdatesDirectionAndVersion() {
        relation.setStatus("rejected");
        relation.setRequestVersion(6L);

        PairRelation resent = service.sendRequest(2L, 1L, "重新邀请");

        assertSame(relation, resent);
        assertEquals(10L, resent.getId());
        assertEquals(2L, resent.getFromUserId());
        assertEquals(1L, resent.getToUserId());
        assertEquals(7L, resent.getRequestVersion());
        assertEquals("pending", resent.getStatus());
        assertEquals("重新邀请", resent.getMessage());
        verify(pairRelationMapper, never()).insert(any(PairRelation.class));
        UpdateWrapper<PairRelation> update = capturedUpdate();
        assertTrue(update.getSqlSet().contains("request_version = request_version + 1"));
        assertTrue(update.getSqlSegment().contains("request_version ="));
        assertTrue(update.getParamNameValuePairs().containsValue(6L));
        verify(notifications).markMatchRequestAsRead(10L, 2L);
        verify(notifications).createNotification(eq(1L), eq(NotificationService.MATCH_REQUEST),
                anyString(), anyString(), eq("match_request"), eq(10L));
    }

    @Test
    void failedResendCasDoesNotChangeVersionOrNotify() {
        relation.setStatus("cancelled");
        when(pairRelationMapper.update(isNull(PairRelation.class), any(UpdateWrapper.class))).thenReturn(0);

        assertCode(ErrorCode.PARAMS_ERROR, () -> service.sendRequest(1L, 2L, "重发"));

        assertEquals(1L, relation.getRequestVersion());
        assertEquals("cancelled", relation.getStatus());
        verifyNoInteractions(notifications);
    }

    @Test
    void pendingSnapshotIsReadOnlyAndAvailableToItsReceiver() {
        assertSame(relation, service.getPendingRequestForConfirmation(10L, 2L));

        verify(pairRelationMapper).selectById(10L);
        verifyNoMoreInteractions(pairRelationMapper);
        verifyNoInteractions(userMapper, notifications);
        assertEquals("pending", relation.getStatus());
        assertEquals(1L, relation.getRequestVersion());
    }

    @Test
    void snapshotRejectsTheSenderAndUnrelatedUsers() {
        assertCode(ErrorCode.NO_AUTH, () -> service.getPendingRequestForConfirmation(10L, 1L));
        assertCode(ErrorCode.NO_AUTH, () -> service.getPendingRequestForConfirmation(10L, 3L));
        verifyNoInteractions(userMapper, notifications);
    }

    @Test
    void snapshotRequiresLoginAValidIdAndAPendingRequest() {
        assertCode(ErrorCode.NOT_LOGIN, () -> service.getPendingRequestForConfirmation(10L, null));
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.getPendingRequestForConfirmation(0L, 2L));
        when(pairRelationMapper.selectById(11L)).thenReturn(null);
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.getPendingRequestForConfirmation(11L, 2L));
        for (String status : List.of("accepted", "rejected", "cancelled", "blocked")) {
            relation.setStatus(status);
            assertCode(ErrorCode.PARAMS_ERROR, () -> service.getPendingRequestForConfirmation(10L, 2L));
        }
        verifyNoInteractions(userMapper, notifications);
    }

    @Test
    void versionedAcceptanceUsesTheExistingNotificationsAndVersionCas() {
        relation.setRequestVersion(6L);

        assertSame(relation, service.decideRequest(10L, 2L, 6L, true));

        assertEquals("accepted", relation.getStatus());
        assertEquals(6L, relation.getRequestVersion());
        UpdateWrapper<PairRelation> update = capturedUpdate();
        assertTrue(update.getSqlSegment().contains("request_version ="));
        assertTrue(update.getParamNameValuePairs().containsValue(6L));
        verifyAcceptanceNotifications();
    }

    @Test
    void versionedRejectionUsesTheExistingNotificationsWithoutIncrementingVersion() {
        assertSame(relation, service.decideRequest(10L, 2L, 1L, false));

        assertEquals("rejected", relation.getStatus());
        assertEquals(1L, relation.getRequestVersion());
        verifyRejectionNotifications();
    }

    @Test
    void cancelledAndResentRequestCannotBeDecidedUsingThePreviousSnapshot() {
        Long expectedVersion = service.getPendingRequestForConfirmation(10L, 2L).getRequestVersion();
        service.cancelRequest(10L, 1L);
        service.sendRequest(1L, 2L, "新一轮邀请");
        assertEquals(2L, relation.getRequestVersion());
        clearInvocations(pairRelationMapper, notifications);

        assertCode(ErrorCode.PARAMS_ERROR, () -> service.decideRequest(10L, 2L, expectedVersion, true));
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.decideRequest(10L, 2L, expectedVersion, false));

        assertEquals("pending", relation.getStatus());
        verify(pairRelationMapper, never()).update(isNull(PairRelation.class), any(UpdateWrapper.class));
        verifyNoInteractions(notifications);
    }

    @Test
    void decisionComparesTheLockedCurrentVersionRatherThanTheInitialRead() {
        when(pairRelationMapper.selectOne(any())).thenReturn(request("pending", 2L));

        assertCode(ErrorCode.PARAMS_ERROR, () -> service.decideRequest(10L, 2L, 1L, true));

        verify(pairRelationMapper, never()).update(isNull(PairRelation.class), any(UpdateWrapper.class));
        verifyNoInteractions(notifications);
    }

    @Test
    void decisionRejectsMissingInvalidOrMismatchedVersions() {
        for (Long expectedVersion : new Long[]{null, 0L, -1L, 2L}) {
            assertCode(ErrorCode.PARAMS_ERROR, () -> service.decideRequest(10L, 2L, expectedVersion, true));
            assertCode(ErrorCode.PARAMS_ERROR, () -> service.decideRequest(10L, 2L, expectedVersion, false));
        }
        relation.setRequestVersion(null);
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.decideRequest(10L, 2L, 1L, true));
        verify(pairRelationMapper, never()).update(isNull(PairRelation.class), any(UpdateWrapper.class));
        verifyNoInteractions(notifications);
    }

    @Test
    void decisionStillRequiresTheCurrentReceiverAndPendingStatus() {
        assertCode(ErrorCode.NO_AUTH, () -> service.decideRequest(10L, 1L, 1L, true));
        assertCode(ErrorCode.NO_AUTH, () -> service.decideRequest(10L, 3L, 1L, false));
        relation.setStatus("cancelled");
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.decideRequest(10L, 2L, 1L, false));
        verify(pairRelationMapper, never()).update(isNull(PairRelation.class), any(UpdateWrapper.class));
        verifyNoInteractions(notifications);
    }

    @Test
    void failedDecisionCasDoesNotNotify() {
        when(pairRelationMapper.update(isNull(PairRelation.class), any(UpdateWrapper.class))).thenReturn(0);

        assertCode(ErrorCode.PARAMS_ERROR, () -> service.decideRequest(10L, 2L, 1L, true));
        assertCode(ErrorCode.PARAMS_ERROR, () -> service.decideRequest(10L, 2L, 1L, false));

        assertEquals("pending", relation.getStatus());
        verifyNoInteractions(notifications);
    }

    @Test
    void directAcceptanceRemainsCompatibleWithoutASuppliedVersion() {
        relation.setRequestVersion(6L);

        service.acceptRequest(10L, 2L);

        assertEquals("accepted", relation.getStatus());
        assertEquals(6L, relation.getRequestVersion());
        verifyAcceptanceNotifications();
    }

    @Test
    void directRejectionRemainsCompatibleWithoutASuppliedVersion() {
        relation.setRequestVersion(6L);

        service.rejectRequest(10L, 2L);

        assertEquals("rejected", relation.getStatus());
        assertEquals(6L, relation.getRequestVersion());
        verifyRejectionNotifications();
    }

    private PairRelation request(String status, Long requestVersion) {
        return PairRelation.builder().id(10L).fromUserId(1L).toUserId(2L)
                .status(status).matchType("friend").message("原始邀请").requestVersion(requestVersion).build();
    }

    private UpdateWrapper<PairRelation> capturedUpdate() {
        ArgumentCaptor<UpdateWrapper<PairRelation>> update = ArgumentCaptor.forClass(UpdateWrapper.class);
        verify(pairRelationMapper).update(isNull(PairRelation.class), update.capture());
        return update.getValue();
    }

    private void verifyAcceptanceNotifications() {
        verify(notifications).markMatchRequestAsRead(10L, 2L);
        verify(notifications).createNotification(eq(1L), eq(NotificationService.MATCH_ACCEPTED),
                anyString(), anyString(), eq("partner"), eq(2L));
        verify(notifications).createNotification(eq(2L), eq(NotificationService.PARTNER_CREATED),
                anyString(), anyString(), eq("partner"), eq(1L));
        verifyNoMoreInteractions(notifications);
    }

    private void verifyRejectionNotifications() {
        verify(notifications).markMatchRequestAsRead(10L, 2L);
        verify(notifications).createNotification(eq(1L), eq(NotificationService.MATCH_REJECTED),
                anyString(), anyString(), eq("partner"), eq(2L));
        verifyNoMoreInteractions(notifications);
    }

    private void assertCode(ErrorCode expectedCode, Runnable operation) {
        BusinessException failure = assertThrows(BusinessException.class, operation::run);
        assertEquals(expectedCode.getCode(), failure.getCode());
    }
}

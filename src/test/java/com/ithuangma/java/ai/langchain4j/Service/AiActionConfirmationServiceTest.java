package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.entity.PairRelation;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AiActionConfirmationServiceTest {
    private PartnerMatchingService partnerMatchingService;
    private UserProfileService userProfileService;
    private TeamService teamService;
    private AiActionConfirmationService service;
    private Clock clock;

    @BeforeEach
    void setUp() {
        partnerMatchingService = mock(PartnerMatchingService.class);
        userProfileService = mock(UserProfileService.class);
        teamService = mock(TeamService.class);
        clock = mock(Clock.class);
        when(clock.instant()).thenReturn(Instant.parse("2026-12-31T10:00:00Z"));
        when(partnerMatchingService.getPendingRequestForConfirmation(anyLong(), eq(1L)))
                .thenAnswer(invocation -> PairRelation.builder().id(invocation.getArgument(0))
                        .fromUserId(2L).toUserId(1L).status("pending").requestVersion(1L).build());
        service = new AiActionConfirmationService(partnerMatchingService, userProfileService, teamService, clock);
    }

    @Test
    void proposingAnActionDoesNotModifyAnyBusinessData() {
        var proposal = service.proposeInvitation("partner:1:7", 2L, "一起学习吗？");

        assertTrue(proposal.description().contains("一起学习吗？"));
        assertEquals(1, service.list(1L, 7L).size());
        assertTrue(service.list(1L, 8L).isEmpty());
        assertTrue(service.list(2L, 7L).isEmpty());
        verifyNoInteractions(partnerMatchingService, userProfileService, teamService);
    }

    @Test
    void confirmationExecutesExactlyOnceAsTheAuthenticatedUser() {
        var proposal = service.proposeInvitation("partner:1:7", 2L, "你好");
        when(partnerMatchingService.sendRequest(1L, 2L, "你好")).thenReturn(new PairRelation());

        assertEquals("伙伴邀请已发送", service.confirm(1L, 7L, proposal.actionId()));
        assertThrows(BusinessException.class, () -> service.confirm(1L, 7L, proposal.actionId()));
        verify(partnerMatchingService).sendRequest(1L, 2L, "你好");
    }

    @Test
    void eachConfirmedActionUsesItsStoredPayloadAndAuthenticatedIdentity() {
        var acceptance = service.proposeRequestDecision("partner:1:7", 3L, true);
        var rejection = service.proposeRequestDecision("partner:1:7", 4L, false);
        var tags = service.proposeTagsUpdate("partner:1:7", " 阅读,AI ");
        var team = service.proposeJoinTeam("partner:1:7", 5L);
        when(teamService.joinTeam(5L, 1L)).thenReturn(true);

        assertEquals("匹配请求已接受", service.confirm(1L, 7L, acceptance.actionId()));
        assertEquals("匹配请求已拒绝", service.confirm(1L, 7L, rejection.actionId()));
        assertEquals("画像标签已更新", service.confirm(1L, 7L, tags.actionId()));
        assertEquals("已加入队伍", service.confirm(1L, 7L, team.actionId()));

        verify(partnerMatchingService).decideRequest(3L, 1L, 1L, true);
        verify(partnerMatchingService).decideRequest(4L, 1L, 1L, false);
        verify(userProfileService).updateUserTags(1L, "阅读,AI");
        verify(teamService).joinTeam(5L, 1L);
        assertTrue(service.list(1L, 7L).isEmpty());
    }

    @Test
    void aFailedWriteCannotBeRetriedUsingTheSameConfirmation() {
        var team = service.proposeJoinTeam("partner:1:7", 5L);
        when(teamService.joinTeam(5L, 1L)).thenReturn(false);

        assertThrows(BusinessException.class, () -> service.confirm(1L, 7L, team.actionId()));
        assertThrows(BusinessException.class, () -> service.confirm(1L, 7L, team.actionId()));
        verify(teamService).joinTeam(5L, 1L);
    }

    @Test
    void anotherUserCannotConsumeTheProposal() {
        var proposal = service.proposeJoinTeam("partner:1:7", 3L);

        assertThrows(BusinessException.class, () -> service.confirm(2L, 7L, proposal.actionId()));
        assertThrows(BusinessException.class, () -> service.dismiss(2L, 7L, proposal.actionId()));
        assertEquals(1, service.list(1L, 7L).size());
        verifyNoInteractions(partnerMatchingService, userProfileService, teamService);
    }

    @Test
    void anotherConversationCannotConsumeTheProposal() {
        var proposal = service.proposeJoinTeam("partner:1:7", 3L);

        assertThrows(BusinessException.class, () -> service.confirm(1L, 8L, proposal.actionId()));
        assertThrows(BusinessException.class, () -> service.dismiss(1L, 8L, proposal.actionId()));
        assertEquals(1, service.list(1L, 7L).size());
        verifyNoInteractions(partnerMatchingService, userProfileService, teamService);
    }

    @Test
    void aNewRequestVersionRequiresANewConfirmationCard() {
        var first = service.proposeRequestDecision("partner:1:7", 3L, true);
        when(partnerMatchingService.getPendingRequestForConfirmation(3L, 1L))
                .thenReturn(PairRelation.builder().id(3L).fromUserId(2L).toUserId(1L)
                        .status("pending").requestVersion(2L).build());
        var second = service.proposeRequestDecision("partner:1:7", 3L, true);
        when(partnerMatchingService.decideRequest(3L, 1L, 1L, true))
                .thenThrow(new BusinessException(com.ithuangma.java.ai.langchain4j.common.ErrorCode.PARAMS_ERROR));

        assertEquals(2, service.list(1L, 7L).size());
        assertThrows(BusinessException.class, () -> service.confirm(1L, 7L, first.actionId()));
        assertEquals("匹配请求已接受", service.confirm(1L, 7L, second.actionId()));
        verify(partnerMatchingService).decideRequest(3L, 1L, 1L, true);
        verify(partnerMatchingService).decideRequest(3L, 1L, 2L, true);
        assertTrue(service.list(1L, 7L).isEmpty());
    }

    @Test
    void dismissedAndExpiredActionsCannotExecute() {
        var cancelled = service.proposeInvitation("partner:1:7", 12L, "你好");
        service.dismiss(1L, 7L, cancelled.actionId());
        assertThrows(BusinessException.class, () -> service.confirm(1L, 7L, cancelled.actionId()));

        var expired = service.proposeJoinTeam("partner:1:7", 3L);
        when(clock.instant()).thenReturn(Instant.parse("2026-12-31T10:11:00Z"));
        assertTrue(service.list(1L, 7L).isEmpty());
        assertThrows(BusinessException.class, () -> service.confirm(1L, 7L, expired.actionId()));
        verifyNoInteractions(partnerMatchingService, userProfileService, teamService);
    }

    @Test
    void duplicateProposalsAreReusedAndTheQueueIsBounded() {
        var original = service.proposeJoinTeam("partner:1:7", 3L);
        assertEquals(original.actionId(), service.proposeJoinTeam("partner:1:7", 3L).actionId());
        for (long teamId = 4; teamId <= 12; teamId++) {
            service.proposeJoinTeam("partner:1:7", teamId);
        }

        assertEquals(10, service.list(1L, 7L).size());
        assertThrows(BusinessException.class, () -> service.proposeJoinTeam("partner:1:8", 20L));
        service.dismiss(1L, 7L, original.actionId());
        service.proposeJoinTeam("partner:1:8", 20L);
        assertEquals(1, service.list(1L, 8L).size());
        verifyNoInteractions(partnerMatchingService, userProfileService, teamService);
    }

    @Test
    void rejectsSelfInvitesAndInvalidConversationIdentities() {
        assertThrows(BusinessException.class, () -> service.proposeInvitation("partner:1:7", 1L, "你好"));
        assertThrows(BusinessException.class, () -> service.proposeJoinTeam("not-a-server-identity", 3L));
        assertThrows(BusinessException.class, () -> service.list(null, 7L));
        verifyNoInteractions(partnerMatchingService, userProfileService, teamService);
    }
}

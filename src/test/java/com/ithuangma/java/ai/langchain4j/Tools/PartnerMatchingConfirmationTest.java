package com.ithuangma.java.ai.langchain4j.Tools;

import com.ithuangma.java.ai.langchain4j.Service.AiActionConfirmationService;
import com.ithuangma.java.ai.langchain4j.Service.PartnerMatchingService;
import com.ithuangma.java.ai.langchain4j.Service.TeamService;
import com.ithuangma.java.ai.langchain4j.Service.UserProfileService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PartnerMatchingConfirmationTest {
    @Test
    void writeToolsOnlyPrepareActionsAndNeverCallBusinessWrites() {
        var matchingService = mock(PartnerMatchingService.class);
        var profileService = mock(UserProfileService.class);
        var teamService = mock(TeamService.class);
        var confirmations = mock(AiActionConfirmationService.class);
        var tools = new PartnerMatchingTools();
        ReflectionTestUtils.setField(tools, "partnerMatchingService", matchingService);
        ReflectionTestUtils.setField(tools, "userProfileService", profileService);
        ReflectionTestUtils.setField(tools, "teamService", teamService);
        ReflectionTestUtils.setField(tools, "confirmationService", confirmations);
        var proposal = new AiActionConfirmationService.Proposal("action-1", "待确认", "请核对",
                Instant.parse("2026-12-31T10:10:00Z"));
        when(confirmations.proposeInvitation("partner:1:7", 2L, "你好")).thenReturn(proposal);
        when(confirmations.proposeRequestDecision("partner:1:7", 3L, true)).thenReturn(proposal);
        when(confirmations.proposeRequestDecision("partner:1:7", 4L, false)).thenReturn(proposal);
        when(confirmations.proposeTagsUpdate("partner:1:7", "阅读,AI")).thenReturn(proposal);
        when(confirmations.proposeJoinTeam("partner:1:7", 5L)).thenReturn(proposal);

        assertTrue(tools.sendMatchRequest("partner:1:7", 2L, "你好").contains("尚未执行"));
        assertTrue(tools.acceptMatchRequest("partner:1:7", 3L).contains("尚未执行"));
        assertTrue(tools.rejectMatchRequest("partner:1:7", 4L).contains("尚未执行"));
        assertTrue(tools.updateUserTags("partner:1:7", "阅读,AI").contains("尚未执行"));
        assertTrue(tools.joinTeam(5L, "partner:1:7").contains("尚未执行"));

        verify(confirmations).proposeInvitation("partner:1:7", 2L, "你好");
        verify(confirmations).proposeRequestDecision("partner:1:7", 3L, true);
        verify(confirmations).proposeRequestDecision("partner:1:7", 4L, false);
        verify(confirmations).proposeTagsUpdate("partner:1:7", "阅读,AI");
        verify(confirmations).proposeJoinTeam("partner:1:7", 5L);
        verifyNoInteractions(matchingService, profileService, teamService);
    }
}

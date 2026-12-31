package com.ithuangma.java.ai.langchain4j.websocket;

import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import io.jsonwebtoken.Claims;
import jakarta.websocket.CloseReason;
import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TeamChatAccountSecurityTest {
    private MongoTemplate mongo;
    private UserPresenceService presence;
    private AccountSecurityService accounts;
    private TeamCollaborationAccess access;
    private ContentSafetyService contentSafety;
    private Session session;
    private RemoteEndpoint.Basic remote;
    private TeamChatWebSocket socket;

    @BeforeEach
    void setUp() {
        mongo = mock(MongoTemplate.class);
        presence = mock(UserPresenceService.class);
        accounts = mock(AccountSecurityService.class);
        access = mock(TeamCollaborationAccess.class);
        contentSafety = mock(ContentSafetyService.class);
        when(contentSafety.filter(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(contentSafety.filterGenerated(anyString(), anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        session = mock(Session.class);
        remote = mock(RemoteEndpoint.Basic.class);
        when(session.getId()).thenReturn("security-connection-8");
        when(session.getQueryString()).thenReturn("token=" + JwtUtils.generateToken(8L, "测试伙伴", 3L));
        when(session.getBasicRemote()).thenReturn(remote);
        socket = new TeamChatWebSocket(mongo, mock(TeamAiTriggerPolicy.class), presence, accounts, access, contentSafety);
    }

    @AfterEach
    void tearDown() {
        socket.onClose();
    }

    @Test
    void revokedTokensCannotOpenAConnectionOrRefreshPresence() throws Exception {
        doThrow(revoked()).when(accounts).validateClaims(any(Claims.class));

        socket.onOpen(session, "6501", "8");

        verify(session).close(argThat(reason -> reason.getCloseCode() == CloseReason.CloseCodes.VIOLATED_POLICY));
        verifyNoInteractions(access, presence, mongo, remote, contentSafety);
    }

    @Test
    void authenticatedNonmembersCannotOpenAConnection() throws Exception {
        when(access.requireMember(6501L, 8L)).thenThrow(new BusinessException(ErrorCode.NO_AUTH));

        socket.onOpen(session, "6501", "8");

        verify(accounts).validateClaims(argThat(claims -> Long.valueOf(8L).equals(claims.get("userId", Long.class))
                && Long.valueOf(3L).equals(claims.get("tokenVersion", Long.class))));
        verify(access).requireMember(6501L, 8L);
        verify(session).close(any(CloseReason.class));
        verifyNoInteractions(presence, mongo, remote, contentSafety);
    }

    @Test
    void revocationAfterOpeningPreventsFurtherMessagesFromBeingStoredOrBroadcast() throws Exception {
        openAndClearInvocations();
        doThrow(revoked()).when(accounts).validateClaims(any(Claims.class));

        socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"不应发送\"}", session);

        verify(session).close(any(CloseReason.class));
        verify(presence).disconnected(8L, "security-connection-8");
        verify(presence, never()).touchActive(anyLong());
        verifyNoInteractions(access, mongo, remote, contentSafety);
    }

    @Test
    void revocationAfterOpeningAlsoPreventsReceivingBroadcasts() throws Exception {
        openAndClearInvocations();
        doThrow(revoked()).when(accounts).validateClaims(any(Claims.class));

        socket.sendMessage("{\"type\":\"MESSAGE\",\"content\":\"不可接收\"}");

        verify(session).close(any(CloseReason.class));
        verify(presence).disconnected(8L, "security-connection-8");
        verifyNoInteractions(access, mongo, remote);
    }

    @Test
    void removedMembersCannotContinueSendingOnExistingConnections() throws Exception {
        openAndClearInvocations();
        when(access.requireMember(6501L, 8L)).thenThrow(new BusinessException(ErrorCode.NO_AUTH));

        socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"不应发送\"}", session);

        verify(accounts).validateClaims(any(Claims.class));
        verify(access).requireMember(6501L, 8L);
        verify(session).close(any(CloseReason.class));
        verifyNoInteractions(mongo, remote, contentSafety);
    }

    @Test
    void everySendAndReceiveRechecksTheClaimsAndNumericTeamMembership() throws Exception {
        openAndClearInvocations();

        socket.sendMessage("{\"type\":\"PING\"}");

        var claims = org.mockito.ArgumentCaptor.forClass(Claims.class);
        verify(accounts).validateClaims(claims.capture());
        assertEquals(3L, claims.getValue().get("tokenVersion", Long.class));
        verify(access).requireMember(6501L, 8L);
        verify(remote).sendText("{\"type\":\"PING\"}");
        clearInvocations(accounts, access, remote);

        socket.onMessage("{\"type\":\"MESSAGE\",\"content\":\"   \"}", session);

        verify(accounts, atLeastOnce()).validateClaims(any(Claims.class));
        verify(access, atLeastOnce()).requireMember(6501L, 8L);
        verifyNoInteractions(mongo);
    }

    private void openAndClearInvocations() {
        socket.onOpen(session, "6501", "8");
        clearInvocations(mongo, presence, accounts, access, contentSafety, remote, session);
    }

    private BusinessException revoked() {
        return new BusinessException("登录状态已失效，请重新登录", ErrorCode.NOT_LOGIN.getCode(), "");
    }
}

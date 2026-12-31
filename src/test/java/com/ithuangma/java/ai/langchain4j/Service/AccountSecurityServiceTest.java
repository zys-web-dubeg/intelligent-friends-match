package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.util.DigestUtils;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AccountSecurityServiceTest {
    private UserMapper users;
    private AccountSecurityService security;
    private User user;

    @BeforeEach
    void setUp() {
        users = mock(UserMapper.class);
        security = new AccountSecurityService(users);
        user = new User();
        user.setId(8L);
        user.setUsername("测试伙伴");
        user.setPassword(hash("password"));
        when(users.selectById(8L)).thenReturn(user);
        when(users.lockAccount(8L)).thenReturn(user);
        when(users.lockOwnedTeamIds(8L)).thenReturn(List.of());
    }

    @Test
    void legacyAndNewUsersDefaultToActiveWithVersionZero() {
        assertEquals("active", user.getAccountStatus());
        assertEquals(0L, user.getTokenVersion());
        user.setAccountStatus(null);
        user.setTokenVersion(null);
        assertEquals("active", user.getAccountStatus());
        assertEquals(0L, user.getTokenVersion());
        user.setAccountStatus("");
        assertEquals("active", user.getAccountStatus());
    }

    @Test
    void accountViewContainsOnlyTheCurrentUsersAccountSummary() {
        LocalDateTime activeTime = LocalDateTime.of(2026, 12, 31, 10, 0);
        user.setLastActiveTime(activeTime);

        var account = security.getAccount(8L);

        assertEquals("测试伙伴", account.username());
        assertEquals(activeTime, account.lastActiveTime());
        assertEquals("active", account.accountStatus());
        assertSame(user, security.requireActive(8L));
        assertTrue(security.isActive(8L));
    }

    @Test
    void missingInvalidAndDeactivatedUsersCannotAct() {
        assertFalse(security.isActive(null));
        assertFalse(security.isActive(0L));
        assertFalse(security.isActive(99L));
        assertThrows(BusinessException.class, () -> security.requireActive(null));
        assertThrows(BusinessException.class, () -> security.requireActive(99L));
        user.setAccountStatus("deactivated");
        assertFalse(security.isActive(8L));
        assertThrows(BusinessException.class, () -> security.requireActive(8L));
        assertThrows(BusinessException.class, () -> security.getAccount(8L));
    }

    @Test
    void claimsWithoutVersionWorkOnlyUntilTheFirstSecurityChange() {
        Claims claims = claims();
        assertDoesNotThrow(() -> security.validateClaims(claims));
        user.setTokenVersion(1L);
        assertThrows(BusinessException.class, () -> security.validateClaims(claims));
        claims.put("tokenVersion", 1);
        assertDoesNotThrow(() -> security.validateClaims(claims));
        claims.put("tokenVersion", 1L);
        assertDoesNotThrow(() -> security.validateClaims(claims));
        user.setAccountStatus("deactivated");
        assertThrows(BusinessException.class, () -> security.validateClaims(claims));
    }

    @Test
    void malformedMissingAndStaleClaimsAreRejected() {
        assertThrows(BusinessException.class, () -> security.validateClaims(null));
        assertThrows(BusinessException.class, () -> security.validateClaims(Jwts.claims()));
        for (Object version : new Object[]{-1L, 1L, "0", 0.5, true}) {
            Claims claims = claims();
            claims.put("tokenVersion", version);
            assertThrows(BusinessException.class, () -> security.validateClaims(claims));
        }
        Claims claims = claims();
        claims.put("userId", "8");
        assertThrows(BusinessException.class, () -> security.validateClaims(claims));
        Claims expired = claims();
        expired.setExpiration(new Date(System.currentTimeMillis() - 5000));
        assertThrows(BusinessException.class, () -> security.validateClaims(expired));
    }

    @Test
    void passwordChangeKeepsLegacyMd5AndAtomicallyBumpsTheVersion() {
        user.setTokenVersion(4L);
        when(users.updatePasswordAndVersion(8L, hash("password"), hash("new-password"), 4L)).thenReturn(1);

        security.changePassword(8L, "password", "new-password");

        verify(users).updatePasswordAndVersion(8L, hash("password"), hash("new-password"), 4L);
        verify(users, never()).deactivateAccount(anyLong(), anyString(), anyLong());
    }

    @Test
    void wrongOldPasswordSamePasswordAndInvalidNewLengthsDoNotWrite() {
        assertThrows(BusinessException.class, () -> security.changePassword(8L, "wrong-password", "new-password"));
        assertThrows(BusinessException.class, () -> security.changePassword(8L, null, "new-password"));
        for (String newPassword : new String[]{"", "short", "      ", "password", "长".repeat(73)}) {
            assertThrows(BusinessException.class, () -> security.changePassword(8L, "password", newPassword));
        }
        assertThrows(BusinessException.class, () -> security.changePassword(8L, "password", null));
        verify(users, never()).updatePasswordAndVersion(anyLong(), anyString(), anyString(), anyLong());
    }

    @Test
    void newPasswordLengthBoundariesAreAcceptedAndLostUpdatesAreRejected() {
        when(users.updatePasswordAndVersion(anyLong(), anyString(), anyString(), anyLong())).thenReturn(1);
        assertDoesNotThrow(() -> security.changePassword(8L, "password", "123456"));
        assertDoesNotThrow(() -> security.changePassword(8L, "password", "字".repeat(72)));
        when(users.updatePasswordAndVersion(anyLong(), anyString(), anyString(), anyLong())).thenReturn(0);
        assertThrows(BusinessException.class, () -> security.changePassword(8L, "password", "new-password"));
    }

    @Test
    void deactivationNeedsTheExactConfirmationAndCorrectPassword() {
        for (String confirmation : new String[]{null, "", "注销", " 注销账号", "注销账号 "}) {
            assertThrows(BusinessException.class, () -> security.deactivate(8L, "password", confirmation));
        }
        assertThrows(BusinessException.class, () -> security.deactivate(8L, "wrong-password", "注销账号"));
        verify(users, never()).deactivateAccount(anyLong(), anyString(), anyLong());
    }

    @Test
    void aCreatorWithOtherTeamMembersMustTransferOrDissolveTheTeam() {
        when(users.lockOwnedTeamIds(8L)).thenReturn(List.of(12L));
        when(users.lockOtherTeamMember(12L, 8L)).thenReturn(9L);

        BusinessException failure = assertThrows(BusinessException.class,
                () -> security.deactivate(8L, "password", "注销账号"));

        assertTrue(failure.getMessage().contains("转移"));
        assertTrue(failure.getMessage().contains("解散"));
        verify(users, never()).deactivateAccount(anyLong(), anyString(), anyLong());
    }

    @Test
    void deactivationWithNoOtherMembersIsLogicalAndRejectsLostUpdates() {
        when(users.lockOwnedTeamIds(8L)).thenReturn(List.of(12L));
        when(users.deactivateAccount(8L, hash("password"), 0L)).thenReturn(1);

        security.deactivate(8L, "password", "注销账号");

        verify(users).lockOtherTeamMember(12L, 8L);
        verify(users).deactivateAccount(8L, hash("password"), 0L);
        verify(users, never()).deleteById(any(java.io.Serializable.class));
        when(users.deactivateAccount(8L, hash("password"), 0L)).thenReturn(0);
        assertThrows(BusinessException.class, () -> security.deactivate(8L, "password", "注销账号"));
        user.setAccountStatus("deactivated");
        assertThrows(BusinessException.class, () -> security.changePassword(8L, "password", "new-password"));
        assertThrows(BusinessException.class, () -> security.deactivate(8L, "password", "注销账号"));
    }

    private Claims claims() {
        Claims claims = Jwts.claims();
        claims.put("userId", 8L);
        claims.put("username", "测试伙伴");
        return claims;
    }

    private String hash(String password) {
        return DigestUtils.md5DigestAsHex(("songsong" + password).getBytes());
    }
}

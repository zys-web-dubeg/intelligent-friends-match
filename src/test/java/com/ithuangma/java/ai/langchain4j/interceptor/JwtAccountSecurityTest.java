package com.ithuangma.java.ai.langchain4j.interceptor;

import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtAccountSecurityTest {
    private UserPresenceService presence;
    private UserMapper users;
    private JwtInterceptor interceptor;
    private User user;

    @BeforeEach
    void setUp() {
        presence = mock(UserPresenceService.class);
        users = mock(UserMapper.class);
        interceptor = new JwtInterceptor(presence);
        ReflectionTestUtils.setField(interceptor, "accountSecurityService", new AccountSecurityService(users));
        user = new User();
        user.setId(8L);
        when(users.selectById(8L)).thenReturn(user);
    }

    @Test
    void matchingClaimsReplaceForgedAttributesAndRefreshPresence() throws Exception {
        user.setTokenVersion(3L);
        MockHttpServletRequest request = request(JwtUtils.generateToken(8L, "测试伙伴", 3L));
        request.setAttribute("userId", 9L);
        request.setAttribute("username", "伪造身份");

        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));

        assertEquals(8L, request.getAttribute("userId"));
        assertEquals("测试伙伴", request.getAttribute("username"));
        verify(presence).touchActive(8L);
        verify(users).selectById(8L);
    }

    @Test
    void theSameLegacyTokenStopsWorkingImmediatelyAfterAVersionChange() throws Exception {
        String token = JwtUtils.generateToken(8L, "测试伙伴");
        assertTrue(interceptor.preHandle(request(token), new MockHttpServletResponse(), new Object()));
        clearInvocations(presence);
        user.setTokenVersion(1L);
        assertDenied(token);
        verify(users, times(2)).selectById(8L);
        verifyNoInteractions(presence);
    }

    @Test
    void deactivatedMissingAndMalformedTokensCannotSupplyAnIdentity() throws Exception {
        String token = JwtUtils.generateToken(8L, "测试伙伴", 0L);
        user.setAccountStatus("deactivated");
        assertDenied(token);
        when(users.selectById(8L)).thenReturn(null);
        assertDenied(token);
        assertDenied("invalid-token");
        MockHttpServletRequest anonymous = new MockHttpServletRequest();
        anonymous.setAttribute("userId", 9L);
        anonymous.setAttribute("username", "伪造身份");
        assertFalse(interceptor.preHandle(anonymous, new MockHttpServletResponse(), new Object()));
        assertNull(anonymous.getAttribute("userId"));
        assertNull(anonymous.getAttribute("username"));
        verifyNoInteractions(presence);
    }

    @Test
    void versionedTokensRetainExistingSigningAndLegacyTokenCompatibility() {
        String versioned = JwtUtils.generateToken(8L, "测试伙伴", 5L);
        assertTrue(JwtUtils.validateToken(versioned));
        assertEquals(5L, JwtUtils.parseToken(versioned).get("tokenVersion", Long.class));
        assertEquals(8L, JwtUtils.parseToken(versioned).get("userId", Long.class));
        assertFalse(JwtUtils.parseToken(JwtUtils.generateToken(8L, "测试伙伴")).containsKey("tokenVersion"));
        assertEquals(0L, JwtUtils.parseToken(JwtUtils.generateToken(8L, "测试伙伴", null))
                .get("tokenVersion", Long.class));
    }

    private void assertDenied(String token) throws Exception {
        MockHttpServletRequest request = request(token);
        request.setAttribute("userId", 9L);
        request.setAttribute("username", "伪造身份");
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(401, response.getStatus());
        assertNull(request.getAttribute("userId"));
        assertNull(request.getAttribute("username"));
    }

    private MockHttpServletRequest request(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }
}

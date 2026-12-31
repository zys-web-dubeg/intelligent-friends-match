package com.ithuangma.java.ai.langchain4j.interceptor;

import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtInterceptorTest {
    private final UserPresenceService presence = mock(UserPresenceService.class);
    private final AccountSecurityService accounts = mock(AccountSecurityService.class);
    private final JwtInterceptor interceptor = new JwtInterceptor(presence);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(interceptor, "accountSecurityService", accounts);
    }

    @Test
    void onlyAuthenticatedRequestsRefreshActivity() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + JwtUtils.generateToken(8L, "测试伙伴"));
        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
        assertEquals(8L, request.getAttribute("userId"));
        verify(accounts).validateClaims(any(Claims.class));
        verify(presence).touchActive(8L);
        clearInvocations(accounts, presence);
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(new MockHttpServletRequest(), response, new Object()));
        assertEquals(401, response.getStatus());
        verifyNoInteractions(accounts, presence);
    }
}

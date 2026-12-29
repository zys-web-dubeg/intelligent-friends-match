package com.ithuangma.java.ai.langchain4j.interceptor;

import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtInterceptorTest {
    private final UserPresenceService presence = mock(UserPresenceService.class);
    private final JwtInterceptor interceptor = new JwtInterceptor(presence);

    @Test
    void onlyAuthenticatedRequestsRefreshActivity() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + JwtUtils.generateToken(8L, "测试伙伴"));
        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
        assertEquals(8L, request.getAttribute("userId"));
        verify(presence).touchActive(8L);
        clearInvocations(presence);
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(new MockHttpServletRequest(), response, new Object()));
        assertEquals(401, response.getStatus());
        verifyNoInteractions(presence);
    }
}

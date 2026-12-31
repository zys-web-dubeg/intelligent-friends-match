package com.ithuangma.java.ai.langchain4j.interceptor;

import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class JwtInterceptor implements HandlerInterceptor {
    private final UserPresenceService userPresenceService;
    @Autowired
    private AccountSecurityService accountSecurityService;

    public JwtInterceptor(UserPresenceService userPresenceService) {
        this.userPresenceService = userPresenceService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        request.removeAttribute("userId");
        request.removeAttribute("username");
        String token = request.getHeader("Authorization");
        if (token != null && token.startsWith("Bearer ")) {
            try {
                Claims claims = JwtUtils.parseToken(token.substring(7));
                accountSecurityService.validateClaims(claims);
                Long userId = claims.get("userId", Long.class);
                String username = claims.get("username", String.class);
                userPresenceService.touchActive(userId);
                request.setAttribute("userId", userId);
                request.setAttribute("username", username);
                return true;
            } catch (BusinessException failure) {
                return unauthorized(response, failure.getMessage());
            } catch (RuntimeException failure) {
                return unauthorized(response, "登录状态无效或已过期，请重新登录");
            }
        }
        return unauthorized(response, "请先登录");
    }

    private boolean unauthorized(HttpServletResponse response, String message) throws java.io.IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":401,\"message\":\"" + message + "\"}");
        return false;
    }
}

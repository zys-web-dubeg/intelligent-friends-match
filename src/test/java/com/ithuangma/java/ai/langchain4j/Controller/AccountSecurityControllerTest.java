package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.dto.AccountSecurityDto;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AccountSecurityControllerTest {
    private AccountSecurityService security;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        security = mock(AccountSecurityService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new AccountSecurityController(security)).build();
    }

    @Test
    void accountViewUsesOnlyTheAuthenticatedIdentity() throws Exception {
        when(security.getAccount(8L)).thenReturn(new AccountSecurityDto("测试伙伴",
                LocalDateTime.of(2026, 12, 31, 10, 0), "active"));

        mockMvc.perform(get("/api/v1/safety/account").requestAttr("userId", 8L).param("userId", "9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data.username").value("测试伙伴"))
                .andExpect(jsonPath("$.data.accountStatus").value("active"))
                .andExpect(jsonPath("$.data.lastActiveTime").exists())
                .andExpect(jsonPath("$.data.password").doesNotExist());
        verify(security).getAccount(8L);
        verifyNoMoreInteractions(security);
    }

    @Test
    void passwordAndDeactivationIgnoreForgedBodyIdentities() throws Exception {
        mockMvc.perform(post("/api/v1/safety/account/password").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":9,\"currentPassword\":\"password\",\"newPassword\":\"new-password\"}"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").isEmpty());
        mockMvc.perform(post("/api/v1/safety/account/deactivate").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":9,\"currentPassword\":\"password\",\"confirmation\":\"注销账号\"}"))
                .andExpect(jsonPath("$.code").value(200));
        verify(security).changePassword(8L, "password", "new-password");
        verify(security).deactivate(8L, "password", "注销账号");
    }

    @Test
    void anonymousRequestsCannotUseQueryOrBodyIdentity() throws Exception {
        mockMvc.perform(get("/api/v1/safety/account").param("userId", "8"))
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(post("/api/v1/safety/account/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":8,\"currentPassword\":\"password\",\"newPassword\":\"new-password\"}"))
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(post("/api/v1/safety/account/deactivate").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":8,\"currentPassword\":\"password\",\"confirmation\":\"注销账号\"}"))
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(security);
    }

    @Test
    void malformedBodiesAndFailuresReturnFriendlyMessagesWithoutSecrets() throws Exception {
        mockMvc.perform(post("/api/v1/safety/account/password").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"currentPassword\":\"secret\","))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("请求参数格式错误"));
        when(security.getAccount(8L)).thenThrow(new BusinessException("账号已注销", 40301, ""));
        mockMvc.perform(get("/api/v1/safety/account").requestAttr("userId", 8L))
                .andExpect(jsonPath("$.code").value(40301))
                .andExpect(jsonPath("$.message").value("账号已注销"));
        when(security.getAccount(8L)).thenThrow(new IllegalStateException("private database details"));
        mockMvc.perform(get("/api/v1/safety/account").requestAttr("userId", 8L))
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("账号安全操作失败，请稍后重试"));
    }
}

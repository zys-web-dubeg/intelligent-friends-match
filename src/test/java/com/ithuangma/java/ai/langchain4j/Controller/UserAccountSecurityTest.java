package com.ithuangma.java.ai.langchain4j.Controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ithuangma.java.ai.langchain4j.Service.StatisticsService;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.Service.UserService;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserAccountSecurityTest {
    private UserService users;
    private UserController controller;
    private MockMvc mockMvc;
    private User active;
    private User deactivated;

    @BeforeEach
    void setUp() {
        users = mock(UserService.class);
        controller = new UserController();
        ReflectionTestUtils.setField(controller, "userService", users);
        ReflectionTestUtils.setField(controller, "userPresenceService", new UserPresenceService(mock(UserMapper.class)));
        ReflectionTestUtils.setField(controller, "statisticsService", mock(StatisticsService.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        active = new User();
        active.setId(8L);
        active.setUsername("测试伙伴");
        active.setPassword("private-password-hash");
        active.setTokenVersion(4L);
        deactivated = new User();
        deactivated.setId(9L);
        deactivated.setUsername("已注销用户");
        deactivated.setAccountStatus("deactivated");
    }

    @Test
    void loginIssuesTheCurrentVersionWithoutSerializingThePasswordHash() throws Exception {
        when(users.login("partner", "password")).thenReturn(active);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("captcha", "ABCD");
        String response = mockMvc.perform(post("/api/user/login").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"partner\",\"password\":\"password\",\"captcha\":\"ABCD\"}"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.user.password").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertFalse(response.contains("private-password-hash"));

        String token = new ObjectMapper().readTree(response).path("data").path("token").asText();
        assertEquals(4L, JwtUtils.parseToken(token).get("tokenVersion", Long.class));
    }

    @Test
    void registrationNeverSerializesTheSavedPasswordHash() throws Exception {
        when(users.register("partner", "password", "13800000000", "partner@example.com")).thenReturn(active);
        mockMvc.perform(post("/api/user/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"partner\",\"password\":\"password\",\"phone\":\"13800000000\",\"email\":\"partner@example.com\"}"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private-password-hash"))));
        assertFalse(active.toString().contains("private-password-hash"));
    }

    @Test
    void allPublicUserLookupsExcludeDeactivatedAccounts() throws Exception {
        when(users.list()).thenReturn(List.of(active, deactivated));
        when(users.list(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class))).thenReturn(List.of(active, deactivated));
        when(users.getById(9L)).thenReturn(deactivated);
        mockMvc.perform(get("/api/user/list"))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(8));
        mockMvc.perform(post("/api/user/batch").contentType(MediaType.APPLICATION_JSON).content("[8,9]"))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(8));
        mockMvc.perform(get("/api/user/9"))
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    void malformedAuthenticationBodiesDoNotExposeOrLogPasswordParsingDetails() throws Exception {
        for (String endpoint : new String[]{"login", "register"}) {
            mockMvc.perform(post("/api/user/" + endpoint).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"password\":\"private-submitted-password\","))
                    .andExpect(jsonPath("$.code").value(400))
                    .andExpect(jsonPath("$.message").value("请求参数格式错误"));
        }
        verifyNoInteractions(users);
    }

}

package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Service.UserService;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import com.ithuangma.java.ai.langchain4j.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.http.MediaType;
import java.util.List;

class UserPublicProfileTest {

    private UserService userService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        UserController controller = new UserController();
        ReflectionTestUtils.setField(controller, "userService", userService);
        ReflectionTestUtils.setField(controller, "userPresenceService", new UserPresenceService(mock(UserMapper.class)));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void returnsOnlyPublicIdentityFields() throws Exception {
        User user = new User();
        user.setId(8L);
        user.setUsername("小林");
        user.setPassword("private-password");
        user.setEmail("private@example.com");
        user.setPhone("13800000000");
        when(userService.getById(8L)).thenReturn(user);

        mockMvc.perform(get("/api/user/8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(8))
                .andExpect(jsonPath("$.data.username").value("小林"))
                .andExpect(jsonPath("$.data.length()").value(4))
                .andExpect(jsonPath("$.data.onlineStatus").value("offline"))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.phone").doesNotExist())
                .andExpect(jsonPath("$.data.email").doesNotExist());
    }

    @Test
    void listAndBatchExposeTheSamePublicFields() throws Exception {
        User user = new User();
        user.setId(8L);
        user.setUsername("小林");
        user.setPassword("private-password");
        when(userService.list()).thenReturn(List.of(user));
        when(userService.list(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class))).thenReturn(List.of(user));
        mockMvc.perform(get("/api/user/list"))
                .andExpect(jsonPath("$.data[0].onlineStatus").value("offline"))
                .andExpect(jsonPath("$.data[0].password").doesNotExist());
        mockMvc.perform(post("/api/user/batch").contentType(MediaType.APPLICATION_JSON).content("[8]"))
                .andExpect(jsonPath("$.data[0].username").value("小林"))
                .andExpect(jsonPath("$.data[0].password").doesNotExist());
    }

    @Test
    void emptyBatchDoesNotQueryAllUsers() throws Exception {
        mockMvc.perform(post("/api/user/batch").contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(jsonPath("$.data").isEmpty());
        verifyNoInteractions(userService);
    }

    @Test
    void returnsNotFoundForMissingUser() throws Exception {
        mockMvc.perform(get("/api/user/99"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void rejectsNonpositiveIdBeforeQuerying() throws Exception {
        for (String userId : new String[]{"0", "-1"}) {
            mockMvc.perform(get("/api/user/" + userId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(400));
        }
        verifyNoInteractions(userService);
    }

    @Test
    void doesNotExposeInternalErrors() throws Exception {
        when(userService.getById(8L)).thenThrow(new IllegalStateException("private database details"));

        mockMvc.perform(get("/api/user/8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("获取用户信息失败"));
    }
}

package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Service.UserProfileService;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.UserProfile;
import com.ithuangma.java.ai.langchain4j.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class UserProfileSaveSecurityTest {
    private UserProfileService profiles;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        profiles = mock(UserProfileService.class);
        UserProfileController controller = new UserProfileController();
        ReflectionTestUtils.setField(controller, "userProfileService", profiles);
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
        when(profiles.saveUserProfile(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void rejectsForgedUserIdentityWithoutSaving() throws Exception {
        mvc.perform(post("/api/v1/user-profile").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":9,\"id\":90}"))
                .andExpect(jsonPath("$.code").value(ErrorCode.NO_AUTH.getCode()));
        verifyNoInteractions(profiles);
    }

    @Test
    void rejectsMissingLoginRatherThanAcceptingBodyIdentity() throws Exception {
        mvc.perform(post("/api/v1/user-profile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":8}"))
                .andExpect(jsonPath("$.code").value(ErrorCode.NOT_LOGIN.getCode()));
        verifyNoInteractions(profiles);
    }

    @Test
    void replacesForgedProfileIdWithTheCurrentUsersDatabaseId() throws Exception {
        when(profiles.getUserProfileByUserId(8L)).thenReturn(UserProfile.builder().id(80L).userId(8L).build());

        mvc.perform(post("/api/v1/user-profile").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":90,\"userId\":8,\"interests\":\"阅读\",\"introduction\":\"我喜欢阅读。\"}"))
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<UserProfile> saved = ArgumentCaptor.forClass(UserProfile.class);
        verify(profiles).saveUserProfile(saved.capture());
        assertEquals(80L, saved.getValue().getId());
        assertEquals(8L, saved.getValue().getUserId());
        assertEquals("阅读", saved.getValue().getInterests());
        assertEquals("我喜欢阅读。", saved.getValue().getIntroduction());
    }

    @Test
    void newProfileDropsBodyIdAndUsesLoginIdentityWhenBodyUserIdIsMissing() throws Exception {
        mvc.perform(post("/api/v1/user-profile").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"id\":90,\"tags\":\"阅读\"}"))
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<UserProfile> saved = ArgumentCaptor.forClass(UserProfile.class);
        verify(profiles).saveUserProfile(saved.capture());
        assertNull(saved.getValue().getId());
        assertEquals(8L, saved.getValue().getUserId());
    }

    @Test
    void introductionOver500CharactersCannotBeSaved() throws Exception {
        mvc.perform(post("/api/v1/user-profile").requestAttr("userId", 8L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"introduction\":\"" + "介".repeat(501) + "\"}"))
                .andExpect(jsonPath("$.code").value(ErrorCode.PARAMS_ERROR.getCode()));
        verifyNoInteractions(profiles);
    }

    @Test
    void rejectsOtherUsersProfileEditsAndRecommendationsBeforeServiceCalls() throws Exception {
        mvc.perform(put("/api/v1/user-profile/9/tags").requestAttr("userId", 8L)
                        .contentType(MediaType.TEXT_PLAIN).content("阅读"))
                .andExpect(jsonPath("$.code").value(ErrorCode.NO_AUTH.getCode()));
        mvc.perform(put("/api/v1/user-profile/9/mbti").requestAttr("userId", 8L)
                        .param("mbtiType", "INTJ"))
                .andExpect(jsonPath("$.code").value(ErrorCode.NO_AUTH.getCode()));
        mvc.perform(put("/api/v1/user-profile/9/avatar").requestAttr("userId", 8L)
                        .contentType(MediaType.TEXT_PLAIN).content("https://example.com/avatar.png"))
                .andExpect(jsonPath("$.code").value(ErrorCode.NO_AUTH.getCode()));
        mvc.perform(get("/api/v1/user-profile/9/similar-users").requestAttr("userId", 8L))
                .andExpect(jsonPath("$.code").value(ErrorCode.NO_AUTH.getCode()));
        verifyNoInteractions(profiles);
    }
}

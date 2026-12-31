package com.ithuangma.java.ai.langchain4j.Service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.ithuangma.java.ai.langchain4j.Service.Impl.UserServiceImpl;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.util.DigestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountSecurityLoginTest {
    @Test
    void deactivatedUsersCannotLoginOrRefreshPresenceEvenWithTheCorrectPassword() {
        UserPresenceService presence = mock(UserPresenceService.class);
        UserServiceImpl users = spy(new UserServiceImpl(presence));
        User user = new User();
        user.setId(8L);
        user.setAccountStatus("deactivated");
        user.setPassword(DigestUtils.md5DigestAsHex("songsongpassword".getBytes()));
        doReturn(user).when(users).getOne(any(Wrapper.class));

        BusinessException failure = assertThrows(BusinessException.class, () -> users.login("partner", "password"));

        assertTrue(failure.getMessage().contains("注销"));
        verifyNoInteractions(presence);
    }

    @Test
    void legacyLoginStillAllowsPasswordsLongerThanTheChangePasswordLimit() {
        UserPresenceService presence = mock(UserPresenceService.class);
        UserServiceImpl users = spy(new UserServiceImpl(presence));
        String password = "密".repeat(73);
        User user = new User();
        user.setId(8L);
        user.setPassword(DigestUtils.md5DigestAsHex(("songsong" + password).getBytes()));
        doReturn(user).when(users).getOne(any(Wrapper.class));

        assertNotNull(users.login("partner", password));
        verify(presence).touchActive(8L);
    }
}

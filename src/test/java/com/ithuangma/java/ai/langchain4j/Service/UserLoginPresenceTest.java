package com.ithuangma.java.ai.langchain4j.Service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.ithuangma.java.ai.langchain4j.Service.Impl.UserServiceImpl;
import com.ithuangma.java.ai.langchain4j.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.util.DigestUtils;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserLoginPresenceTest {
    @Test
    void successfulLoginRefreshesActivityButFailedLoginDoesNot() {
        UserPresenceService presence = mock(UserPresenceService.class);
        UserServiceImpl service = spy(new UserServiceImpl(presence));
        User user = new User();
        user.setId(8L);
        user.setPassword(DigestUtils.md5DigestAsHex("songsongpassword".getBytes(StandardCharsets.UTF_8)));
        doReturn(user).when(service).getOne(any(Wrapper.class));
        assertNotNull(service.login("partner", "password").getLastActiveTime());
        verify(presence).touchActive(8L);
        clearInvocations(presence);
        assertThrows(RuntimeException.class, () -> service.login("partner", "incorrect"));
        verifyNoInteractions(presence);
    }
}

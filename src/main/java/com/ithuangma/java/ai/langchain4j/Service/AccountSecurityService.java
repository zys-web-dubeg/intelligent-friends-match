package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.dto.AccountSecurityDto;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import io.jsonwebtoken.Claims;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;

import java.util.Date;

@Service
public class AccountSecurityService {
    private static final String SALT = "songsong";

    private final UserMapper userMapper;

    public AccountSecurityService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public User requireActive(Long userId) {
        requireUserId(userId);
        return requireActiveAccount(userMapper.selectById(userId));
    }

    public boolean isActive(Long userId) {
        if (userId == null || userId <= 0) {
            return false;
        }
        User user = userMapper.selectById(userId);
        return user != null && "active".equals(user.getAccountStatus());
    }

    public void validateClaims(Claims claims) {
        if (claims == null) {
            throw invalidToken();
        }
        long userId = claimNumber(claims.get("userId"));
        if (userId <= 0) {
            throw invalidToken();
        }
        long tokenVersion = claims.containsKey("tokenVersion") ? claimNumber(claims.get("tokenVersion")) : 0L;
        if (tokenVersion < 0) {
            throw invalidToken();
        }
        Date expiration;
        try {
            expiration = claims.getExpiration();
        } catch (RuntimeException failure) {
            throw invalidToken();
        }
        if (expiration != null && !expiration.after(new Date())) {
            throw invalidToken();
        }
        User user = requireActive(userId);
        if (user.getTokenVersion() != tokenVersion) {
            throw invalidToken();
        }
    }

    public AccountSecurityDto getAccount(Long userId) {
        User user = requireActive(userId);
        return new AccountSecurityDto(user.getUsername(), user.getLastActiveTime(), user.getAccountStatus());
    }

    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, String currentPassword, String newPassword) {
        requireUserId(userId);
        if (StringUtils.isBlank(currentPassword)) {
            throw invalidParameters("请输入当前密码");
        }
        if (StringUtils.isBlank(newPassword) || newPassword.length() < 6 || newPassword.length() > 72) {
            throw invalidParameters("新密码须为6至72个字符");
        }
        User user = requireActiveAccount(userMapper.lockAccount(userId));
        String currentPasswordHash = requirePassword(user, currentPassword);
        String newPasswordHash = hashPassword(newPassword);
        if (currentPasswordHash.equals(newPasswordHash)) {
            throw invalidParameters("新密码不能与当前密码相同");
        }
        if (userMapper.updatePasswordAndVersion(userId, currentPasswordHash, newPasswordHash, user.getTokenVersion()) != 1) {
            throw invalidToken();
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deactivate(Long userId, String currentPassword, String confirmation) {
        requireUserId(userId);
        if (!"注销账号".equals(confirmation)) {
            throw invalidParameters("请输入“注销账号”确认操作");
        }
        if (StringUtils.isBlank(currentPassword)) {
            throw invalidParameters("请输入当前密码");
        }
        User user = requireActiveAccount(userMapper.lockAccount(userId));
        String currentPasswordHash = requirePassword(user, currentPassword);
        for (Long teamId : userMapper.lockOwnedTeamIds(userId)) {
            if (userMapper.lockOtherTeamMember(teamId, userId) != null) {
                throw new BusinessException("您创建的队伍仍有其他成员，请先转移创建者身份或解散队伍后再注销",
                        ErrorCode.FORBIDDEN.getCode(), "");
            }
        }
        if (userMapper.deactivateAccount(userId, currentPasswordHash, user.getTokenVersion()) != 1) {
            throw invalidToken();
        }
    }

    private void requireUserId(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException("请先登录", ErrorCode.NOT_LOGIN.getCode(), "");
        }
    }

    private User requireActiveAccount(User user) {
        if (user == null) {
            throw invalidToken();
        }
        if (!"active".equals(user.getAccountStatus())) {
            throw new BusinessException("账号已注销或停用，无法继续操作", ErrorCode.FORBIDDEN.getCode(), "");
        }
        return user;
    }

    private long claimNumber(Object value) {
        if (value instanceof Long number) {
            return number;
        }
        if (value instanceof Integer number) {
            return number.longValue();
        }
        if (value instanceof Short number) {
            return number.longValue();
        }
        if (value instanceof Byte number) {
            return number.longValue();
        }
        throw invalidToken();
    }

    private String requirePassword(User user, String currentPassword) {
        String currentPasswordHash = hashPassword(currentPassword);
        if (!currentPasswordHash.equals(user.getPassword())) {
            throw new BusinessException("当前密码不正确", ErrorCode.AUTH_ERROR.getCode(), "");
        }
        return currentPasswordHash;
    }

    private String hashPassword(String password) {
        return DigestUtils.md5DigestAsHex((SALT + password).getBytes());
    }

    private BusinessException invalidParameters(String message) {
        return new BusinessException(message, ErrorCode.PARAMS_ERROR.getCode(), "");
    }

    private BusinessException invalidToken() {
        return new BusinessException("登录状态已失效，请重新登录", ErrorCode.NOT_LOGIN.getCode(), "");
    }
}

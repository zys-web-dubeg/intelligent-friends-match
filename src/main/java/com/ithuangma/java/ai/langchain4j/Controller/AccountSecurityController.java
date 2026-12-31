package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.dto.AccountSecurityDto;
import com.ithuangma.java.ai.langchain4j.dto.AccountSecurityDto.DeactivateRequest;
import com.ithuangma.java.ai.langchain4j.dto.AccountSecurityDto.PasswordRequest;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.function.Function;

@RestController
@RequestMapping("/api/v1/safety/account")
@Tag(name = "账号安全")
public class AccountSecurityController {
    private final AccountSecurityService accountSecurityService;

    public AccountSecurityController(AccountSecurityService accountSecurityService) {
        this.accountSecurityService = accountSecurityService;
    }

    @GetMapping
    @Operation(summary = "获取本人账号信息")
    public Result<AccountSecurityDto> getAccount(HttpServletRequest request) {
        return execute(request, accountSecurityService::getAccount);
    }

    @PostMapping("/password")
    @Operation(summary = "修改本人密码", description = "当前密码正确且新密码为6至72个字符、与旧密码不同；成功后所有旧令牌失效，前端须退出登录。")
    public Result<Void> changePassword(HttpServletRequest request, @RequestBody(required = false) PasswordRequest body) {
        return execute(request, userId -> {
            accountSecurityService.changePassword(userId, body == null ? null : body.getCurrentPassword(),
                    body == null ? null : body.getNewPassword());
            return null;
        });
    }

    @PostMapping("/deactivate")
    @Operation(summary = "注销本人账号", description = "需要当前密码及精确确认文字“注销账号”；逻辑停用并保留历史，所有旧令牌失效。")
    public Result<Void> deactivate(HttpServletRequest request, @RequestBody(required = false) DeactivateRequest body) {
        return execute(request, userId -> {
            accountSecurityService.deactivate(userId, body == null ? null : body.getCurrentPassword(),
                    body == null ? null : body.getConfirmation());
            return null;
        });
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Void> invalidRequest() {
        return Result.fail(400, "请求参数格式错误");
    }

    private <Response> Result<Response> execute(HttpServletRequest request, Function<Long, Response> action) {
        Object userIdAttribute = request.getAttribute("userId");
        if (!(userIdAttribute instanceof Long userId) || userId <= 0) {
            return Result.fail(401, "请先登录");
        }
        try {
            return Result.ok(action.apply(userId));
        } catch (BusinessException failure) {
            return Result.fail(failure.getCode(), failure.getMessage());
        } catch (RuntimeException failure) {
            return Result.fail(500, "账号安全操作失败，请稍后重试");
        }
    }
}

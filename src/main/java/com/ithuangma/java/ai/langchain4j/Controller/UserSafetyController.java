package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.UserSafetyService;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.BlockRequest;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.BlockView;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.Privacy;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.Relationship;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.ReportReceipt;
import com.ithuangma.java.ai.langchain4j.dto.UserSafetyDto.ReportRequest;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;
import java.util.function.Function;

@RestController
@RequestMapping("/api/v1/safety")
public class UserSafetyController {
    private final UserSafetyService safety;

    public UserSafetyController(UserSafetyService safety) {
        this.safety = safety;
    }

    @GetMapping("/privacy")
    public Result<Privacy> privacy(HttpServletRequest request) {
        return execute(request, safety::privacy);
    }

    @PutMapping("/privacy")
    public Result<Privacy> updatePrivacy(HttpServletRequest request, @RequestBody(required = false) Privacy body) {
        return execute(request, userId -> safety.updatePrivacy(userId, body));
    }

    @GetMapping("/blocks")
    public Result<List<BlockView>> blocks(HttpServletRequest request) {
        return execute(request, safety::listBlocks);
    }

    @PostMapping("/blocks")
    public Result<Void> block(HttpServletRequest request, @RequestBody(required = false) BlockRequest body) {
        return execute(request, userId -> {
            safety.block(userId, body);
            return null;
        });
    }

    @DeleteMapping("/blocks/{targetUserId}")
    public Result<Void> unblock(HttpServletRequest request, @PathVariable Long targetUserId) {
        return execute(request, userId -> {
            safety.unblock(userId, targetUserId);
            return null;
        });
    }

    @PostMapping("/reports")
    public Result<ReportReceipt> report(HttpServletRequest request, @RequestBody(required = false) ReportRequest body) {
        return execute(request, userId -> safety.report(userId, body));
    }

    @GetMapping("/users/{targetUserId}/relationship")
    public Result<Relationship> relationship(HttpServletRequest request, @PathVariable Long targetUserId) {
        return execute(request, userId -> safety.relationship(userId, targetUserId));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public Result<Void> invalidRequest() {
        return Result.fail(400, "请求参数格式错误");
    }

    private <Response> Result<Response> execute(HttpServletRequest request, Function<Long, Response> action) {
        try {
            if (!(request.getAttribute("userId") instanceof Long userId) || userId <= 0) {
                return Result.fail(401, "请先登录");
            }
            return Result.ok(action.apply(userId));
        } catch (BusinessException failure) {
            return Result.fail(failure.getCode(), failure.getMessage());
        } catch (Exception failure) {
            return Result.fail(500, "安全设置操作失败，请稍后重试");
        }
    }
}

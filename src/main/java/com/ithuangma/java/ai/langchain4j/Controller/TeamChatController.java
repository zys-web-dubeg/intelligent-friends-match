package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.Story.ChatMessage;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chat")
public class TeamChatController {
    private final TeamCollaborationAccess access;

    public TeamChatController(TeamCollaborationAccess access) {
        this.access = access;
    }

    @PostMapping("/team/{teamId}/ai-response")
    public Result<Void> handleAiResponse(@PathVariable Long teamId, @RequestBody(required = false) ChatMessage message,
                                         HttpServletRequest request) {
        if (!(request.getAttribute("userId") instanceof Long userId)) {
            return Result.fail(401, "请先登录");
        }
        try {
            access.requireMember(teamId, userId);
            return Result.fail(410, "请在队伍群聊中使用助手按钮，连续对话会自动保留上下文");
        } catch (BusinessException failure) {
            return Result.fail(failure.getCode(), failure.getMessage());
        }
    }
}

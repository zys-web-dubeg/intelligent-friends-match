package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/team-ai")
public class TeamAIController {
    private final TeamCollaborationAccess access;

    public TeamAIController(TeamCollaborationAccess access) {
        this.access = access;
    }

    @PostMapping("/reply/{teamId}/{userId}")
    public Result<Void> teamAiReply(@PathVariable Long teamId, @PathVariable Long userId,
                                    @RequestBody(required = false) TeamMessageRequest body, HttpServletRequest request) {
        if (!(request.getAttribute("userId") instanceof Long currentUserId) || !currentUserId.equals(userId)) {
            return Result.fail(403, "只能以当前登录身份发起请求");
        }
        return retiredEndpoint(teamId, currentUserId);
    }

    @PostMapping("/join-conversation/{teamId}")
    public Result<Void> joinConversation(@PathVariable Long teamId, @RequestParam(required = false) String topic,
                                         HttpServletRequest request) {
        if (!(request.getAttribute("userId") instanceof Long userId)) {
            return Result.fail(401, "请先登录");
        }
        return retiredEndpoint(teamId, userId);
    }

    private Result<Void> retiredEndpoint(Long teamId, Long userId) {
        try {
            access.requireMember(teamId, userId);
            return Result.fail(410, "请在队伍群聊中使用助手按钮开启对话");
        } catch (BusinessException failure) {
            return Result.fail(failure.getCode(), failure.getMessage());
        }
    }

    public record TeamMessageRequest(String message) {
    }
}

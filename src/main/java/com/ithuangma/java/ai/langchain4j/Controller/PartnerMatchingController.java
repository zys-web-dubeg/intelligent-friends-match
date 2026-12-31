package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.ChatForm;
import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.PartnerMatchingService;
import com.ithuangma.java.ai.langchain4j.Service.StatisticsService;
import com.ithuangma.java.ai.langchain4j.assistant.PartnerMatchingAgent;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.PairRelation;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.util.PartnerConversationIdentity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

@RestController
@Slf4j
@Tag(name = "智能伙伴匹配")
@RequestMapping("/api/v1/partners")
public class PartnerMatchingController {
    @Autowired
    private PartnerMatchingService partnerMatchingService;

    @Autowired
    private PartnerMatchingAgent partnerMatchingAgent;

    @Autowired
    private StatisticsService statisticsService;

    @Autowired
    private ContentSafetyService contentSafetyService;

    @Operation(summary = "与智能匹配助手对话")
    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Map<String, String>>> chatWithAssistant(@RequestBody ChatForm chatForm,
                                                                        @RequestAttribute("userId") Long userId) {
        requireUserId(userId);
        if (chatForm == null || chatForm.getMessage() == null || chatForm.getMessage().isBlank()
                || chatForm.getMessage().codePointCount(0, chatForm.getMessage().length()) > 2000) {
            throw new BusinessException("请输入1到2000个字符的消息", ErrorCode.PARAMS_ERROR.getCode(), "");
        }
        String memoryId = PartnerConversationIdentity.memoryId(userId, chatForm.getMemoryId());
        String message = contentSafetyService.filter(chatForm.getMessage(), "partner_chat.input");
        statisticsService.recordApiRequest("partner_matching_agent");
        return contentSafetyService.filterStream(Flux.defer(() -> partnerMatchingAgent.chat(
                        memoryId, "[当前登录用户ID: " + userId + "] " + message)), "partner_chat.output")
                .map(content -> ServerSentEvent.builder(Map.of("content", content)).event("message").build())
                .concatWithValues(ServerSentEvent.builder(Map.of("content", "")).event("done").build())
                .onErrorResume(failure -> {
                    log.warn("scene=partner_chat.output");
                    return Flux.just(ServerSentEvent.builder(Map.of("content", "AI匹配服务暂时不可用，请稍后重试"))
                            .event("error").build());
                });
    }

    @GetMapping("/recommend/{userId}")
    public Result<List<PartnerMatchingService.PartnerCandidate>> recommendPartners(
            @PathVariable Long userId,
            @RequestAttribute("userId") Long currentUserId,
            @RequestParam(defaultValue = "friend") String matchType,
            @RequestParam(defaultValue = "5") int limit) {
        requireOwner(userId, currentUserId);
        if (limit < 1 || limit > 50) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "推荐数量必须在1到50之间");
        }
        return Result.ok(partnerMatchingService.findPotentialPartners(currentUserId, matchType, limit));
    }

    @PostMapping("/request")
    public Result<PairRelation> sendRequest(@RequestBody SendRequestParam param,
                                            @RequestAttribute("userId") Long userId) {
        requireUserId(userId);
        if (param == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "匹配请求不能为空");
        }
        return Result.ok(partnerMatchingService.sendRequest(
                userId, param.getToUserId(), param.getMessage()));
    }

    @PostMapping("/accept/{requestId}")
    public Result<PairRelation> acceptRequest(@PathVariable Long requestId,
                                              @RequestAttribute("userId") Long userId) {
        return Result.ok(partnerMatchingService.acceptRequest(requestId, userId));
    }

    @PostMapping("/reject/{requestId}")
    public Result<PairRelation> rejectRequest(@PathVariable Long requestId,
                                              @RequestAttribute("userId") Long userId) {
        return Result.ok(partnerMatchingService.rejectRequest(requestId, userId));
    }

    @GetMapping("/matches/{userId}")
    public Result<List<PartnerMatchingService.MatchedPartner>> getMatches(
            @PathVariable Long userId, @RequestAttribute("userId") Long currentUserId) {
        requireOwner(userId, currentUserId);
        return Result.ok(partnerMatchingService.getMyMatches(currentUserId));
    }

    @GetMapping("/pending/{userId}")
    public Result<List<PairRelation>> getPendingRequests(
            @PathVariable Long userId, @RequestAttribute("userId") Long currentUserId) {
        requireOwner(userId, currentUserId);
        return Result.ok(partnerMatchingService.getPendingRequests(currentUserId));
    }

    @GetMapping("/sent/{userId}")
    public Result<List<PairRelation>> getSentRequests(
            @PathVariable Long userId, @RequestAttribute("userId") Long currentUserId) {
        requireOwner(userId, currentUserId);
        return Result.ok(partnerMatchingService.getSentRequests(currentUserId));
    }

    @PostMapping("/cancel/{requestId}")
    public Result<String> cancelRequest(@PathVariable Long requestId,
                                        @RequestAttribute("userId") Long userId) {
        partnerMatchingService.cancelRequest(requestId, userId);
        return Result.ok("请求已取消");
    }

    @PostMapping("/unmatch/{relationId}")
    public Result<String> unmatch(@PathVariable Long relationId,
                                  @RequestAttribute("userId") Long userId) {
        partnerMatchingService.unmatch(relationId, userId);
        return Result.ok("已解除匹配");
    }

    private void requireOwner(Long userId, Long currentUserId) {
        requireUserId(currentUserId);
        if (!currentUserId.equals(userId)) {
            throw new BusinessException(ErrorCode.NO_AUTH, "只能查看自己的匹配数据");
        }
    }

    private void requireUserId(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN);
        }
    }

    public static class SendRequestParam {
        private Long toUserId;
        private String message;

        public Long getToUserId() { return toUserId; }
        public void setToUserId(Long toUserId) { this.toUserId = toUserId; }
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
    }
}

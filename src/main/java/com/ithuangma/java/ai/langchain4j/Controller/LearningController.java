package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.ChatForm;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.StatisticsService;
import com.ithuangma.java.ai.langchain4j.assistant.LearningAgent;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

@RestController
@Tag(name = "学习智能助手陈俊辉")
@RequestMapping("/api/learning")
public class LearningController {
    @Autowired
    private LearningAgent learningAgent;
    
    @Autowired
    private StatisticsService statisticsService;

    @Autowired
    private ContentSafetyService contentSafetyService;

    @Operation(summary = "学习助手陈俊辉的聊天接口")
    @PostMapping(value = "/chat", produces = "text/stream;charset=utf-8")
    public Flux<String> chat(@RequestBody ChatForm chatForm, @RequestAttribute("userId") Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException("请先登录后再使用AI助手", ErrorCode.NOT_LOGIN.getCode(), "");
        }
        if (chatForm == null || chatForm.getMessage() == null || chatForm.getMessage().isBlank()
                || chatForm.getMessage().codePointCount(0, chatForm.getMessage().length()) > 2000) {
            throw new BusinessException("请输入1到2000个字符的消息", ErrorCode.PARAMS_ERROR.getCode(), "");
        }
        if (chatForm.getMemoryId() == null || chatForm.getMemoryId() < 0) {
            throw new BusinessException("会话ID无效，请重新开始对话", ErrorCode.PARAMS_ERROR.getCode(), "");
        }
        String memoryId = "learning:" + userId + ":" + chatForm.getMemoryId();
        String message = contentSafetyService.filter(chatForm.getMessage(), "learning.input");
        // 记录API请求统计
        statisticsService.recordApiRequest("learning");
        
        return contentSafetyService.filterStream(
                Flux.defer(() -> learningAgent.chat(memoryId, message)), "learning.output");
    }
}

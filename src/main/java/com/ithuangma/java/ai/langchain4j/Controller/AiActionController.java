package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.AiActionConfirmationService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/partners/ai-actions")
public class AiActionController {
    private final AiActionConfirmationService confirmationService;

    public AiActionController(AiActionConfirmationService confirmationService) {
        this.confirmationService = confirmationService;
    }

    @GetMapping
    public Result<List<AiActionConfirmationService.Proposal>> list(
            @RequestAttribute(value = "userId", required = false) Long userId,
            @RequestParam("memoryId") Long memoryId) {
        return Result.ok(confirmationService.list(userId, memoryId));
    }

    @PostMapping("/{actionId}/confirm")
    public Result<String> confirm(@RequestAttribute(value = "userId", required = false) Long userId,
                                  @RequestParam("memoryId") Long memoryId,
                                  @PathVariable("actionId") String actionId) {
        return Result.ok(confirmationService.confirm(userId, memoryId, actionId));
    }

    @DeleteMapping("/{actionId}")
    public Result<Void> dismiss(@RequestAttribute(value = "userId", required = false) Long userId,
                                @RequestParam("memoryId") Long memoryId,
                                @PathVariable("actionId") String actionId) {
        confirmationService.dismiss(userId, memoryId, actionId);
        return Result.ok(null);
    }
}

package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.TeamActivityService;
import com.ithuangma.java.ai.langchain4j.Service.TeamActivityService.ActivityView;
import com.ithuangma.java.ai.langchain4j.Service.TeamActivityService.CreateActivityRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/teams/{teamId}/activities")
public class TeamActivityController {
    private final TeamActivityService teamActivityService;

    public TeamActivityController(TeamActivityService teamActivityService) {
        this.teamActivityService = teamActivityService;
    }

    @GetMapping
    public Result<List<ActivityView>> getActivities(@PathVariable Long teamId,
                                                     @RequestAttribute("userId") Long userId) {
        return Result.ok(teamActivityService.getActivities(teamId, userId));
    }

    @GetMapping("/{activityId}")
    public Result<ActivityView> getActivity(@PathVariable Long teamId, @PathVariable Long activityId,
                                             @RequestAttribute("userId") Long userId) {
        return Result.ok(teamActivityService.getActivity(teamId, activityId, userId));
    }

    @PostMapping
    public Result<ActivityView> createActivity(@PathVariable Long teamId,
                                               @RequestAttribute("userId") Long userId,
                                               @RequestBody(required = false) CreateActivityRequest request) {
        return Result.ok(teamActivityService.createActivity(teamId, userId, request));
    }

    @PostMapping("/{activityId}/join")
    public Result<ActivityView> joinActivity(@PathVariable Long teamId, @PathVariable Long activityId,
                                             @RequestAttribute("userId") Long userId) {
        return Result.ok(teamActivityService.joinActivity(teamId, activityId, userId));
    }

    @DeleteMapping("/{activityId}/join")
    public Result<ActivityView> leaveActivity(@PathVariable Long teamId, @PathVariable Long activityId,
                                              @RequestAttribute("userId") Long userId) {
        return Result.ok(teamActivityService.leaveActivity(teamId, activityId, userId));
    }

    @PostMapping("/{activityId}/cancel")
    public Result<ActivityView> cancelActivity(@PathVariable Long teamId, @PathVariable Long activityId,
                                               @RequestAttribute("userId") Long userId) {
        return Result.ok(teamActivityService.cancelActivity(teamId, activityId, userId));
    }
}

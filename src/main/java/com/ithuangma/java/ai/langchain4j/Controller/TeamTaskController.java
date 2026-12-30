package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.TeamTaskService;
import com.ithuangma.java.ai.langchain4j.Service.TeamTaskService.TaskRequest;
import com.ithuangma.java.ai.langchain4j.Service.TeamTaskService.TaskStatusRequest;
import com.ithuangma.java.ai.langchain4j.entity.TeamTask;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/teams/{teamId}/tasks")
public class TeamTaskController {
    private final TeamTaskService teamTaskService;

    public TeamTaskController(TeamTaskService teamTaskService) {
        this.teamTaskService = teamTaskService;
    }

    @GetMapping
    public Result<List<TeamTask>> listTasks(
            @PathVariable("teamId") Long teamId,
            @RequestAttribute(value = "userId", required = false) Long userId,
            @RequestParam(name = "status", required = false) String status) {
        return Result.ok(teamTaskService.listTasks(teamId, userId, status));
    }

    @PostMapping
    public Result<TeamTask> createTask(
            @PathVariable("teamId") Long teamId,
            @RequestAttribute(value = "userId", required = false) Long userId,
            @RequestBody(required = false) TaskRequest body) {
        return Result.ok(teamTaskService.createTask(teamId, userId, body));
    }

    @PutMapping("/{taskId}")
    public Result<TeamTask> updateTask(
            @PathVariable("teamId") Long teamId,
            @PathVariable("taskId") Long taskId,
            @RequestAttribute(value = "userId", required = false) Long userId,
            @RequestBody(required = false) TaskRequest body) {
        return Result.ok(teamTaskService.updateTask(teamId, taskId, userId, body));
    }

    @PatchMapping("/{taskId}/status")
    public Result<TeamTask> updateTaskStatus(
            @PathVariable("teamId") Long teamId,
            @PathVariable("taskId") Long taskId,
            @RequestAttribute(value = "userId", required = false) Long userId,
            @RequestBody(required = false) TaskStatusRequest body) {
        return Result.ok(teamTaskService.updateTaskStatus(teamId, taskId, userId, body));
    }

    @DeleteMapping("/{taskId}")
    public Result<Void> deleteTask(
            @PathVariable("teamId") Long teamId,
            @PathVariable("taskId") Long taskId,
            @RequestAttribute(value = "userId", required = false) Long userId) {
        teamTaskService.deleteTask(teamId, taskId, userId);
        return Result.ok(null);
    }
}

package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.entity.TeamTask;

import java.time.LocalDateTime;
import java.util.List;

public interface TeamTaskService {
    List<TeamTask> listTasks(Long teamId, Long userId, String status);

    TeamTask createTask(Long teamId, Long userId, TaskRequest body);

    TeamTask updateTask(Long teamId, Long taskId, Long userId, TaskRequest body);

    TeamTask updateTaskStatus(Long teamId, Long taskId, Long userId, TaskStatusRequest body);

    void deleteTask(Long teamId, Long taskId, Long userId);

    record TaskRequest(String title, String description, Long assigneeId, LocalDateTime dueTime) {
    }

    record TaskStatusRequest(String status) {
    }
}

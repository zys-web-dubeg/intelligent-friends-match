package com.ithuangma.java.ai.langchain4j.Service.Impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.Service.TeamTaskService;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.TeamMemberRelation;
import com.ithuangma.java.ai.langchain4j.entity.TeamTask;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.TeamTaskMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
public class TeamTaskServiceImpl implements TeamTaskService {
    private static final String TODO = "todo";
    private static final String DOING = "doing";
    private static final String DONE = "done";
    private static final Set<String> STATUSES = Set.of(TODO, DOING, DONE);

    private final TeamTaskMapper teamTaskMapper;
    private final TeamCollaborationAccess collaborationAccess;

    public TeamTaskServiceImpl(TeamTaskMapper teamTaskMapper, TeamCollaborationAccess collaborationAccess) {
        this.teamTaskMapper = teamTaskMapper;
        this.collaborationAccess = collaborationAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TeamTask> listTasks(Long teamId, Long userId, String status) {
        requireMember(teamId, userId);
        if (status != null) {
            requireStatus(status);
        }
        return teamTaskMapper.selectList(new QueryWrapper<TeamTask>()
                .eq("team_id", teamId)
                .eq(status != null, "status", status)
                .orderByDesc("create_time", "id"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TeamTask createTask(Long teamId, Long userId, TaskRequest body) {
        requireMember(teamId, userId);
        TaskRequest request = validateRequest(body);
        collaborationAccess.requireAssignee(teamId, request.assigneeId());
        requireDueTime(request.dueTime(), null);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        TeamTask task = TeamTask.builder()
                .teamId(teamId)
                .title(request.title())
                .description(request.description())
                .assigneeId(request.assigneeId())
                .dueTime(request.dueTime())
                .status(TODO)
                .creatorId(userId)
                .createTime(now)
                .updateTime(now)
                .build();
        if (teamTaskMapper.insert(task) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "任务保存失败");
        }
        return task;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TeamTask updateTask(Long teamId, Long taskId, Long userId, TaskRequest body) {
        TeamMemberRelation member = requireMember(teamId, userId);
        requirePositiveId(taskId, "任务ID");
        TaskRequest request = validateRequest(body);
        TeamTask task = requireTaskForUpdate(teamId, taskId);
        requireEditor(task, member, userId);
        collaborationAccess.requireAssignee(teamId, request.assigneeId());
        requireDueTime(request.dueTime(), task.getDueTime());
        LocalDateTime updateTime = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        boolean unchanged = Objects.equals(task.getTitle(), request.title())
                && Objects.equals(task.getDescription(), request.description())
                && Objects.equals(task.getAssigneeId(), request.assigneeId())
                && Objects.equals(task.getDueTime(), request.dueTime())
                && Objects.equals(task.getUpdateTime(), updateTime);
        if (!unchanged && teamTaskMapper.update(null, new UpdateWrapper<TeamTask>()
                .eq("team_id", teamId)
                .eq("id", taskId)
                .set("title", request.title())
                .set("description", request.description())
                .set("assignee_id", request.assigneeId())
                .set("due_time", request.dueTime())
                .set("update_time", updateTime)) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "任务更新失败");
        }
        task.setTitle(request.title());
        task.setDescription(request.description());
        task.setAssigneeId(request.assigneeId());
        task.setDueTime(request.dueTime());
        task.setUpdateTime(updateTime);
        return task;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TeamTask updateTaskStatus(Long teamId, Long taskId, Long userId, TaskStatusRequest body) {
        TeamMemberRelation member = requireMember(teamId, userId);
        requirePositiveId(taskId, "任务ID");
        if (body == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "任务状态请求体不能为空");
        }
        String status = body.status();
        requireStatus(status);
        TeamTask task = requireTaskForUpdate(teamId, taskId);
        if (!userId.equals(task.getCreatorId()) && !userId.equals(task.getAssigneeId())
                && !collaborationAccess.isManager(member)) {
            throw new BusinessException(ErrorCode.NO_AUTH, "仅任务创建者、负责人或管理员可以推进任务状态");
        }
        String currentStatus = task.getStatus();
        if (status.equals(currentStatus)) {
            return task;
        }
        if (!(TODO.equals(currentStatus) && DOING.equals(status))
                && !(DOING.equals(currentStatus) && DONE.equals(status))) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "任务状态仅允许按todo、doing、done顺序推进");
        }
        LocalDateTime updateTime = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        if (teamTaskMapper.update(null, new UpdateWrapper<TeamTask>()
                .eq("team_id", teamId)
                .eq("id", taskId)
                .eq("status", currentStatus)
                .set("status", status)
                .set("update_time", updateTime)) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "任务状态更新失败");
        }
        task.setStatus(status);
        task.setUpdateTime(updateTime);
        return task;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTask(Long teamId, Long taskId, Long userId) {
        TeamMemberRelation member = requireMember(teamId, userId);
        requirePositiveId(taskId, "任务ID");
        TeamTask task = requireTaskForUpdate(teamId, taskId);
        requireEditor(task, member, userId);
        if (teamTaskMapper.delete(new QueryWrapper<TeamTask>()
                .eq("team_id", teamId)
                .eq("id", taskId)) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "任务删除失败");
        }
    }

    private TeamMemberRelation requireMember(Long teamId, Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN, "请先登录");
        }
        requirePositiveId(teamId, "队伍ID");
        return collaborationAccess.requireMember(teamId, userId);
    }

    private TeamTask requireTaskForUpdate(Long teamId, Long taskId) {
        TeamTask task = teamTaskMapper.selectForUpdate(teamId, taskId);
        if (task == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "任务不存在或不属于当前队伍");
        }
        return task;
    }

    private void requireEditor(TeamTask task, TeamMemberRelation member, Long userId) {
        if (!userId.equals(task.getCreatorId()) && !collaborationAccess.isManager(member)) {
            throw new BusinessException(ErrorCode.NO_AUTH, "仅任务创建者或管理员可以修改和删除任务");
        }
    }

    private TaskRequest validateRequest(TaskRequest body) {
        if (body == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "任务请求体不能为空");
        }
        String title = body.title() == null ? "" : body.title().strip();
        int titleLength = title.codePointCount(0, title.length());
        if (titleLength < 1 || titleLength > 100) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "任务标题去除首尾空白后需为1至100个字符");
        }
        String description = body.description();
        if (description != null && description.codePointCount(0, description.length()) > 10000) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "任务描述最多10000个字符");
        }
        if (body.assigneeId() != null) {
            requirePositiveId(body.assigneeId(), "负责人ID");
        }
        LocalDateTime dueTime = body.dueTime() == null ? null
                : body.dueTime().truncatedTo(ChronoUnit.SECONDS);
        return new TaskRequest(title, description, body.assigneeId(), dueTime);
    }

    private void requireDueTime(LocalDateTime dueTime, LocalDateTime currentDueTime) {
        if (dueTime != null && !dueTime.equals(currentDueTime)
                && dueTime.isBefore(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS))) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "新设置的截止时间不能早于当前时间");
        }
    }

    private void requireStatus(String status) {
        if (status == null || !STATUSES.contains(status)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "任务状态必须为todo、doing或done");
        }
    }

    private void requirePositiveId(Long identifier, String label) {
        if (identifier == null || identifier <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, label + "必须为正整数");
        }
    }
}

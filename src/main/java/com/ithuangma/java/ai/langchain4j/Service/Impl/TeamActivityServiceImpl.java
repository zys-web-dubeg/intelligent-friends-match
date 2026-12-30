package com.ithuangma.java.ai.langchain4j.Service.Impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ithuangma.java.ai.langchain4j.Service.NotificationService;
import com.ithuangma.java.ai.langchain4j.Service.TeamActivityService;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.TeamActivity;
import com.ithuangma.java.ai.langchain4j.entity.TeamActivityMember;
import com.ithuangma.java.ai.langchain4j.entity.TeamMemberRelation;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.TeamActivityMapper;
import com.ithuangma.java.ai.langchain4j.mapper.TeamActivityMemberMapper;
import com.ithuangma.java.ai.langchain4j.mapper.TeamMemberRelationMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class TeamActivityServiceImpl implements TeamActivityService {
    private final TeamActivityMapper teamActivityMapper;
    private final TeamActivityMemberMapper teamActivityMemberMapper;
    private final TeamMemberRelationMapper teamMemberRelationMapper;
    private final TeamCollaborationAccess access;
    private final NotificationService notificationService;

    public TeamActivityServiceImpl(TeamActivityMapper teamActivityMapper,
                                   TeamActivityMemberMapper teamActivityMemberMapper,
                                   TeamMemberRelationMapper teamMemberRelationMapper,
                                   TeamCollaborationAccess access, NotificationService notificationService) {
        this.teamActivityMapper = teamActivityMapper;
        this.teamActivityMemberMapper = teamActivityMemberMapper;
        this.teamMemberRelationMapper = teamMemberRelationMapper;
        this.access = access;
        this.notificationService = notificationService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActivityView> getActivities(Long teamId, Long userId) {
        access.requireMember(teamId, userId);
        List<TeamActivity> activities = teamActivityMapper.selectList(new QueryWrapper<TeamActivity>()
                .eq("team_id", teamId).orderByDesc("start_time", "id"));
        if (activities.isEmpty()) {
            return List.of();
        }
        List<Long> activityIds = activities.stream().map(TeamActivity::getId).toList();
        Map<Long, List<TeamActivityMember>> participants = teamActivityMemberMapper.selectList(
                        new QueryWrapper<TeamActivityMember>().in("activity_id", activityIds)
                                .orderByAsc("create_time", "id"))
                .stream().collect(Collectors.groupingBy(TeamActivityMember::getActivityId));
        return activities.stream().map(activity -> toView(activity,
                participants.getOrDefault(activity.getId(), List.of()), userId)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ActivityView getActivity(Long teamId, Long activityId, Long userId) {
        access.requireMember(teamId, userId);
        TeamActivity activity = requireActivity(teamId, activityId, false);
        return toView(activity, getParticipants(activityId, false), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ActivityView createActivity(Long teamId, Long userId, CreateActivityRequest request) {
        access.requireMember(teamId, userId);
        if (request == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "活动内容不能为空");
        }
        String title = requireText(request.title(), 100, "活动标题");
        String location = requireText(request.location(), 500, "活动地点或线上链接");
        String description = optionalText(request.description());
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime startTime = request.startTime() == null ? null
                : request.startTime().truncatedTo(ChronoUnit.SECONDS);
        if (startTime == null || !startTime.isAfter(now)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请选择未来的活动开始时间");
        }
        if (request.maxParticipants() == null || request.maxParticipants() < 1
                || request.maxParticipants() > 10000) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "活动人数必须在1到10000之间");
        }
        TeamActivity activity = TeamActivity.builder().teamId(teamId).title(title).description(description)
                .startTime(startTime).location(location).maxParticipants(request.maxParticipants())
                .creatorId(userId).status("open").createTime(now).updateTime(now).build();
        if (teamActivityMapper.insert(activity) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "创建活动失败");
        }
        List<TeamMemberRelation> members = teamMemberRelationMapper.selectList(
                new QueryWrapper<TeamMemberRelation>().eq("team_id", teamId));
        for (TeamMemberRelation member : members) {
            if (!userId.equals(member.getUserId())) {
                notificationService.createNotification(member.getUserId(), NotificationService.TEAM_ACTIVITY,
                        "新的队伍活动", "队伍发布了活动「" + title + "」，进入队伍查看详情并报名。",
                        "team", teamId);
            }
        }
        return toView(activity, List.of(), userId);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public ActivityView joinActivity(Long teamId, Long activityId, Long userId) {
        access.requireMember(teamId, userId);
        TeamActivity activity = requireActivity(teamId, activityId, true);
        requireOpen(activity);
        List<TeamActivityMember> participants = getParticipants(activityId, true);
        if (participants.stream().anyMatch(participant -> userId.equals(participant.getUserId()))) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "你已报名该活动，请勿重复报名");
        }
        if (participants.size() >= activity.getMaxParticipants()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "活动报名人数已满");
        }
        TeamActivityMember participant = TeamActivityMember.builder().activityId(activityId).userId(userId)
                .createTime(LocalDateTime.now()).build();
        if (teamActivityMemberMapper.insert(participant) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "活动报名失败");
        }
        participants.add(participant);
        return toView(activity, participants, userId);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public ActivityView leaveActivity(Long teamId, Long activityId, Long userId) {
        access.requireMember(teamId, userId);
        TeamActivity activity = requireActivity(teamId, activityId, true);
        requireOpen(activity);
        List<TeamActivityMember> participants = getParticipants(activityId, true);
        TeamActivityMember participant = participants.stream()
                .filter(member -> userId.equals(member.getUserId())).findFirst().orElse(null);
        if (participant != null) {
            if (teamActivityMemberMapper.deleteById(participant.getId()) != 1) {
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "取消报名失败");
            }
            participants.remove(participant);
        }
        return toView(activity, participants, userId);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public ActivityView cancelActivity(Long teamId, Long activityId, Long userId) {
        TeamMemberRelation member = access.requireMember(teamId, userId);
        TeamActivity activity = requireActivity(teamId, activityId, true);
        if (!userId.equals(activity.getCreatorId()) && !access.isManager(member)) {
            throw new BusinessException(ErrorCode.NO_AUTH, "仅活动创建人或队伍管理员可以取消活动");
        }
        List<TeamActivityMember> participants = getParticipants(activityId, true);
        if ("cancelled".equals(activity.getStatus())) {
            return toView(activity, participants, userId);
        }
        requireOpen(activity);
        activity.setStatus("cancelled");
        activity.setUpdateTime(LocalDateTime.now());
        if (teamActivityMapper.updateById(activity) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "取消活动失败");
        }
        for (TeamActivityMember participant : participants) {
            if (!userId.equals(participant.getUserId())) {
                notificationService.createNotification(participant.getUserId(), NotificationService.TEAM_ACTIVITY,
                        "队伍活动已取消", "你报名的活动「" + activity.getTitle() + "」已取消，请留意队伍后续安排。",
                        "team", teamId);
            }
        }
        return toView(activity, participants, userId);
    }

    private TeamActivity requireActivity(Long teamId, Long activityId, boolean lock) {
        if (activityId == null || activityId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "活动ID无效");
        }
        QueryWrapper<TeamActivity> query = new QueryWrapper<TeamActivity>()
                .eq("id", activityId).eq("team_id", teamId);
        if (lock) {
            query.last("FOR UPDATE");
        }
        TeamActivity activity = teamActivityMapper.selectOne(query);
        if (activity == null) {
            throw new BusinessException(ErrorCode.NULL_ERROR, "活动不存在或不属于当前队伍");
        }
        return activity;
    }

    private List<TeamActivityMember> getParticipants(Long activityId, boolean lock) {
        QueryWrapper<TeamActivityMember> query = new QueryWrapper<TeamActivityMember>()
                .eq("activity_id", activityId).orderByAsc("create_time", "id");
        if (lock) {
            query.last("FOR UPDATE");
        }
        return new ArrayList<>(teamActivityMemberMapper.selectList(query));
    }

    private void requireOpen(TeamActivity activity) {
        if (!"open".equals(activity.getStatus()) || !activity.getStartTime().isAfter(LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "活动已开始或已取消，无法更改报名和活动状态");
        }
    }

    private ActivityView toView(TeamActivity activity, List<TeamActivityMember> participants, Long userId) {
        List<Long> participantIds = participants.stream().map(TeamActivityMember::getUserId).toList();
        String status = "open".equals(activity.getStatus())
                && !activity.getStartTime().isAfter(LocalDateTime.now()) ? "ended" : activity.getStatus();
        return new ActivityView(activity.getId(), activity.getTeamId(), activity.getTitle(),
                activity.getDescription(), activity.getStartTime(), activity.getLocation(),
                activity.getMaxParticipants(), activity.getCreatorId(), status, activity.getCreateTime(),
                activity.getUpdateTime(), participantIds.size(), participantIds.contains(userId), participantIds);
    }

    private String requireText(String value, int maxLength, String label) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, label + "需为1到" + maxLength + "个字符");
        }
        String text = value.strip();
        if (text.isEmpty() || text.codePointCount(0, text.length()) > maxLength) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, label + "需为1到" + maxLength + "个字符");
        }
        return text;
    }

    private String optionalText(String value) {
        if (value != null && value.codePointCount(0, value.length()) > 10000) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "活动描述不能超过10000个字符");
        }
        return value == null ? null : value.trim();
    }
}

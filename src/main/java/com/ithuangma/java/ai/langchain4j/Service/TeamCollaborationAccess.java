package com.ithuangma.java.ai.langchain4j.Service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.TeamMemberRelation;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.TeamMemberRelationMapper;
import com.ithuangma.java.ai.langchain4j.mapper.TeamProfileMapper;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
public class TeamCollaborationAccess {
    private static final Set<String> MANAGER_ROLES = Set.of("admin", "owner", "creator");

    private final TeamProfileMapper teamProfileMapper;
    private final TeamMemberRelationMapper teamMemberRelationMapper;

    public TeamCollaborationAccess(TeamProfileMapper teamProfileMapper,
                                   TeamMemberRelationMapper teamMemberRelationMapper) {
        this.teamProfileMapper = teamProfileMapper;
        this.teamMemberRelationMapper = teamMemberRelationMapper;
    }

    public TeamMemberRelation requireMember(Long teamId, Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN);
        }
        if (teamId == null || teamId <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "队伍ID无效");
        }
        if (teamProfileMapper.selectById(teamId) == null) {
            throw new BusinessException(ErrorCode.NULL_ERROR, "队伍不存在");
        }
        TeamMemberRelation member = findMember(teamId, userId);
        if (member == null) {
            throw new BusinessException(ErrorCode.NO_AUTH, "仅队伍成员可以使用协作功能");
        }
        return member;
    }

    public boolean isManager(TeamMemberRelation member) {
        return member != null && member.getRole() != null
                && MANAGER_ROLES.contains(member.getRole());
    }

    public void requireManager(TeamMemberRelation member) {
        if (!isManager(member)) {
            throw new BusinessException(ErrorCode.NO_AUTH, "仅队伍创建者或管理员可以操作");
        }
    }

    public void requireAssignee(Long teamId, Long assigneeId) {
        if (assigneeId != null && (assigneeId <= 0 || findMember(teamId, assigneeId) == null)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "任务负责人必须是当前队伍成员");
        }
    }

    private TeamMemberRelation findMember(Long teamId, Long userId) {
        return teamMemberRelationMapper.selectOne(new QueryWrapper<TeamMemberRelation>()
                .eq("team_id", teamId).eq("user_id", userId));
    }
}

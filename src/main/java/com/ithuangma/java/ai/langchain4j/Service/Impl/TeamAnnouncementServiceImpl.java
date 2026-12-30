package com.ithuangma.java.ai.langchain4j.Service.Impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ithuangma.java.ai.langchain4j.Service.TeamAnnouncementService;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.TeamAnnouncement;
import com.ithuangma.java.ai.langchain4j.entity.TeamMemberRelation;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.TeamAnnouncementMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

@Service
public class TeamAnnouncementServiceImpl implements TeamAnnouncementService {
    private final TeamAnnouncementMapper teamAnnouncementMapper;
    private final TeamCollaborationAccess collaborationAccess;

    public TeamAnnouncementServiceImpl(TeamAnnouncementMapper teamAnnouncementMapper,
                                       TeamCollaborationAccess collaborationAccess) {
        this.teamAnnouncementMapper = teamAnnouncementMapper;
        this.collaborationAccess = collaborationAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TeamAnnouncement> listAnnouncements(Long teamId, Long userId) {
        requireMember(teamId, userId);
        return teamAnnouncementMapper.selectList(new QueryWrapper<TeamAnnouncement>()
                .eq("team_id", teamId)
                .orderByDesc("pinned", "create_time", "id"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TeamAnnouncement createAnnouncement(Long teamId, Long userId, AnnouncementRequest body) {
        collaborationAccess.requireManager(requireMember(teamId, userId));
        AnnouncementRequest request = validateRequest(body);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        TeamAnnouncement announcement = TeamAnnouncement.builder()
                .teamId(teamId)
                .title(request.title())
                .content(request.content())
                .authorId(userId)
                .pinned(request.pinned())
                .createTime(now)
                .updateTime(now)
                .build();
        if (teamAnnouncementMapper.insert(announcement) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "公告保存失败");
        }
        return announcement;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public TeamAnnouncement updateAnnouncement(Long teamId, Long announcementId, Long userId,
                                              AnnouncementRequest body) {
        collaborationAccess.requireManager(requireMember(teamId, userId));
        requirePositiveId(announcementId, "公告ID");
        AnnouncementRequest request = validateRequest(body);
        TeamAnnouncement announcement = requireAnnouncementForUpdate(teamId, announcementId);
        LocalDateTime updateTime = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        boolean unchanged = Objects.equals(announcement.getTitle(), request.title())
                && Objects.equals(announcement.getContent(), request.content())
                && Objects.equals(announcement.getPinned(), request.pinned())
                && Objects.equals(announcement.getUpdateTime(), updateTime);
        if (!unchanged && teamAnnouncementMapper.update(null, new UpdateWrapper<TeamAnnouncement>()
                .eq("team_id", teamId)
                .eq("id", announcementId)
                .set("title", request.title())
                .set("content", request.content())
                .set("pinned", request.pinned())
                .set("update_time", updateTime)) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "公告更新失败");
        }
        announcement.setTitle(request.title());
        announcement.setContent(request.content());
        announcement.setPinned(request.pinned());
        announcement.setUpdateTime(updateTime);
        return announcement;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAnnouncement(Long teamId, Long announcementId, Long userId) {
        collaborationAccess.requireManager(requireMember(teamId, userId));
        requirePositiveId(announcementId, "公告ID");
        requireAnnouncementForUpdate(teamId, announcementId);
        if (teamAnnouncementMapper.delete(new QueryWrapper<TeamAnnouncement>()
                .eq("team_id", teamId)
                .eq("id", announcementId)) != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "公告删除失败");
        }
    }

    private TeamMemberRelation requireMember(Long teamId, Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN, "请先登录");
        }
        requirePositiveId(teamId, "队伍ID");
        return collaborationAccess.requireMember(teamId, userId);
    }

    private TeamAnnouncement requireAnnouncementForUpdate(Long teamId, Long announcementId) {
        TeamAnnouncement announcement = teamAnnouncementMapper.selectForUpdate(teamId, announcementId);
        if (announcement == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "公告不存在或不属于当前队伍");
        }
        return announcement;
    }

    private AnnouncementRequest validateRequest(AnnouncementRequest body) {
        if (body == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "公告请求体不能为空");
        }
        String title = body.title() == null ? "" : body.title().strip();
        int titleLength = title.codePointCount(0, title.length());
        if (titleLength < 1 || titleLength > 100) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "公告标题去除首尾空白后需为1至100个字符");
        }
        String content = body.content();
        if (content == null || content.isBlank() || content.codePointCount(0, content.length()) > 10000) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "公告内容不能为空且最多10000个字符");
        }
        return new AnnouncementRequest(title, content, Boolean.TRUE.equals(body.pinned()));
    }

    private void requirePositiveId(Long identifier, String label) {
        if (identifier == null || identifier <= 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, label + "必须为正整数");
        }
    }
}

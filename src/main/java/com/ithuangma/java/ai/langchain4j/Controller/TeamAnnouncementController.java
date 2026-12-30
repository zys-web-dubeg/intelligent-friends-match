package com.ithuangma.java.ai.langchain4j.Controller;

import com.ithuangma.java.ai.langchain4j.Bean.Result;
import com.ithuangma.java.ai.langchain4j.Service.TeamAnnouncementService;
import com.ithuangma.java.ai.langchain4j.Service.TeamAnnouncementService.AnnouncementRequest;
import com.ithuangma.java.ai.langchain4j.entity.TeamAnnouncement;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/teams/{teamId}/announcements")
public class TeamAnnouncementController {
    private final TeamAnnouncementService teamAnnouncementService;

    public TeamAnnouncementController(TeamAnnouncementService teamAnnouncementService) {
        this.teamAnnouncementService = teamAnnouncementService;
    }

    @GetMapping
    public Result<List<TeamAnnouncement>> listAnnouncements(
            @PathVariable("teamId") Long teamId,
            @RequestAttribute(value = "userId", required = false) Long userId) {
        return Result.ok(teamAnnouncementService.listAnnouncements(teamId, userId));
    }

    @PostMapping
    public Result<TeamAnnouncement> createAnnouncement(
            @PathVariable("teamId") Long teamId,
            @RequestAttribute(value = "userId", required = false) Long userId,
            @RequestBody(required = false) AnnouncementRequest body) {
        return Result.ok(teamAnnouncementService.createAnnouncement(teamId, userId, body));
    }

    @PutMapping("/{announcementId}")
    public Result<TeamAnnouncement> updateAnnouncement(
            @PathVariable("teamId") Long teamId,
            @PathVariable("announcementId") Long announcementId,
            @RequestAttribute(value = "userId", required = false) Long userId,
            @RequestBody(required = false) AnnouncementRequest body) {
        return Result.ok(teamAnnouncementService.updateAnnouncement(teamId, announcementId, userId, body));
    }

    @DeleteMapping("/{announcementId}")
    public Result<Void> deleteAnnouncement(
            @PathVariable("teamId") Long teamId,
            @PathVariable("announcementId") Long announcementId,
            @RequestAttribute(value = "userId", required = false) Long userId) {
        teamAnnouncementService.deleteAnnouncement(teamId, announcementId, userId);
        return Result.ok(null);
    }
}

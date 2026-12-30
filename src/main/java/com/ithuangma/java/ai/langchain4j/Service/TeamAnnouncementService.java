package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.entity.TeamAnnouncement;

import java.util.List;

public interface TeamAnnouncementService {
    List<TeamAnnouncement> listAnnouncements(Long teamId, Long userId);

    TeamAnnouncement createAnnouncement(Long teamId, Long userId, AnnouncementRequest body);

    TeamAnnouncement updateAnnouncement(Long teamId, Long announcementId, Long userId,
                                       AnnouncementRequest body);

    void deleteAnnouncement(Long teamId, Long announcementId, Long userId);

    record AnnouncementRequest(String title, String content, Boolean pinned) {
    }
}

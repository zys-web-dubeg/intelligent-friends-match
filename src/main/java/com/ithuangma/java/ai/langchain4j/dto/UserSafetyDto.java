package com.ithuangma.java.ai.langchain4j.dto;

import java.time.LocalDateTime;

public final class UserSafetyDto {
    private UserSafetyDto() {
    }

    public record Privacy(Boolean showOnlineStatus, Boolean showLastActiveTime, Boolean allowStrangerMatch,
                          Boolean allowStrangerMessage, Boolean allowTeamInvite) {
    }

    public record BlockRequest(Long targetUserId, String reason) {
    }

    public record BlockView(Long id, Long blockedUserId, String username, String reason, LocalDateTime createTime) {
    }

    public record ReportRequest(Long reportedUserId, String reportType, String description) {
    }

    public record ReportReceipt(Long id, String status) {
    }

    public record Relationship(boolean blockedByMe, boolean interactionAllowed, boolean canMatch,
                               boolean canTeamInvite, boolean targetActive) {
    }
}

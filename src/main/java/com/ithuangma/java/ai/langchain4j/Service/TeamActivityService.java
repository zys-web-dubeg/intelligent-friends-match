package com.ithuangma.java.ai.langchain4j.Service;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;
import java.util.List;

public interface TeamActivityService {
    List<ActivityView> getActivities(Long teamId, Long userId);

    ActivityView getActivity(Long teamId, Long activityId, Long userId);

    ActivityView createActivity(Long teamId, Long userId, CreateActivityRequest request);

    ActivityView joinActivity(Long teamId, Long activityId, Long userId);

    ActivityView leaveActivity(Long teamId, Long activityId, Long userId);

    ActivityView cancelActivity(Long teamId, Long activityId, Long userId);

    record CreateActivityRequest(String title, String description, LocalDateTime startTime,
                                 String location, Integer maxParticipants) {
    }

    record ActivityView(@JsonSerialize(using = ToStringSerializer.class) Long id,
                        @JsonSerialize(using = ToStringSerializer.class) Long teamId,
                        String title, String description,
                        LocalDateTime startTime, String location, Integer maxParticipants,
                        @JsonSerialize(using = ToStringSerializer.class) Long creatorId,
                        String status, LocalDateTime createTime,
                        LocalDateTime updateTime, int participantCount, boolean joined,
                        @JsonSerialize(contentUsing = ToStringSerializer.class) List<Long> participantUserIds) {
    }
}

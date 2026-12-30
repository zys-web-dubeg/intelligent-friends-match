package com.ithuangma.java.ai.langchain4j.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("team_activity")
public class TeamActivity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private String title;
    private String description;
    private LocalDateTime startTime;
    private String location;
    private Integer maxParticipants;
    private Long creatorId;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}

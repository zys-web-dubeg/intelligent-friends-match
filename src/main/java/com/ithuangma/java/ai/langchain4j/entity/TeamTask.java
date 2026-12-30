package com.ithuangma.java.ai.langchain4j.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("team_task")
public class TeamTask {
    @TableId(type = IdType.AUTO)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long teamId;

    private String title;

    private String description;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long assigneeId;

    private LocalDateTime dueTime;

    private String status;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long creatorId;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}

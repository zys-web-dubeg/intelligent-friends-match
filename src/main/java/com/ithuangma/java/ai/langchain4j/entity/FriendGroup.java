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
@TableName("friend_group")
public class FriendGroup {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long ownerId;

    private String name;

    private Integer sortOrder;

    private Boolean isDefault;

    private String defaultKey;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}

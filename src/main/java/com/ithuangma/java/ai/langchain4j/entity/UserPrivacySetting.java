package com.ithuangma.java.ai.langchain4j.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("user_privacy_setting")
public class UserPrivacySetting {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Boolean showOnlineStatus;
    private Boolean showLastActiveTime;
    private Boolean allowStrangerMatch;
    private Boolean allowStrangerMessage;
    private Boolean allowTeamInvite;
    private LocalDateTime updateTime;
}

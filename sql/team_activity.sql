CREATE TABLE IF NOT EXISTS `team_activity` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '活动ID',
    `team_id` BIGINT NOT NULL COMMENT '所属队伍ID',
    `title` VARCHAR(100) NOT NULL COMMENT '活动标题',
    `description` TEXT NULL COMMENT '活动描述',
    `start_time` DATETIME NOT NULL COMMENT '开始时间',
    `location` VARCHAR(500) NOT NULL COMMENT '地点或线上链接',
    `max_participants` INT NOT NULL COMMENT '最大报名人数',
    `creator_id` BIGINT NOT NULL COMMENT '创建人用户ID',
    `status` VARCHAR(16) NOT NULL DEFAULT 'open' COMMENT '活动状态: open, cancelled; 开始后展示ended',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_activity_team_time` (`team_id`, `start_time`, `id`),
    CONSTRAINT `fk_activity_team` FOREIGN KEY (`team_id`) REFERENCES `team_profile` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='队伍活动表';

CREATE TABLE IF NOT EXISTS `team_activity_member` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '报名ID',
    `activity_id` BIGINT NOT NULL COMMENT '活动ID',
    `user_id` BIGINT NOT NULL COMMENT '报名用户ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '报名时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_activity_user` (`activity_id`, `user_id`),
    KEY `idx_activity_member_user` (`user_id`, `activity_id`),
    CONSTRAINT `fk_activity_member_activity` FOREIGN KEY (`activity_id`) REFERENCES `team_activity` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='队伍活动报名表';

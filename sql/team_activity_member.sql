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
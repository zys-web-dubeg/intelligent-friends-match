CREATE TABLE IF NOT EXISTS `notification` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '通知ID',
    `user_id` BIGINT NOT NULL COMMENT '通知所属用户ID',
    `type` VARCHAR(32) NOT NULL COMMENT '通知类型',
    `title` VARCHAR(200) NOT NULL COMMENT '通知标题',
    `content` TEXT NOT NULL COMMENT '通知内容',
    `target_type` VARCHAR(32) NOT NULL COMMENT '目标类型: team, match_request, partner',
    `target_id` BIGINT NOT NULL COMMENT '目标ID',
    `is_read` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否已读',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_notification_user_time` (`user_id`, `create_time`, `id`),
    KEY `idx_notification_user_read_time` (`user_id`, `is_read`, `create_time`, `id`),
    KEY `idx_notification_request` (`user_id`, `target_type`, `target_id`, `type`, `is_read`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户通知表';

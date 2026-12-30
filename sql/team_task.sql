CREATE TABLE IF NOT EXISTS `team_task` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '任务ID',
    `team_id` BIGINT NOT NULL COMMENT '所属队伍ID',
    `title` VARCHAR(100) NOT NULL COMMENT '任务标题',
    `description` TEXT NULL COMMENT '任务描述',
    `assignee_id` BIGINT NULL COMMENT '负责人用户ID',
    `due_time` DATETIME NULL COMMENT '截止时间',
    `status` VARCHAR(16) NOT NULL DEFAULT 'todo' COMMENT '任务状态: todo, doing, done',
    `creator_id` BIGINT NOT NULL COMMENT '创建人用户ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_task_team_status` (`team_id`, `status`, `create_time`, `id`),
    KEY `idx_task_assignee` (`team_id`, `assignee_id`),
    CONSTRAINT `fk_task_team` FOREIGN KEY (`team_id`) REFERENCES `team_profile` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='队伍任务表';

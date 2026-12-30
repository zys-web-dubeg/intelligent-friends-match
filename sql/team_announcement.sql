CREATE TABLE IF NOT EXISTS `team_announcement` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '公告ID',
    `team_id` BIGINT NOT NULL COMMENT '所属队伍ID',
    `title` VARCHAR(100) NOT NULL COMMENT '公告标题',
    `content` TEXT NOT NULL COMMENT '公告内容',
    `author_id` BIGINT NOT NULL COMMENT '发布人用户ID',
    `pinned` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否置顶',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_announcement_team_order` (`team_id`, `pinned`, `create_time`, `id`),
    CONSTRAINT `fk_announcement_team` FOREIGN KEY (`team_id`) REFERENCES `team_profile` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='队伍公告表';

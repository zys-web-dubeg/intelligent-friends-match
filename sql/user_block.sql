CREATE TABLE IF NOT EXISTS `user_block` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL,
    `blocked_user_id` BIGINT NOT NULL,
    `reason` VARCHAR(200) NOT NULL DEFAULT '',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_block` (`user_id`, `blocked_user_id`),
    KEY `idx_blocked_user` (`blocked_user_id`),
    CONSTRAINT `fk_user_block_owner` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`),
    CONSTRAINT `fk_user_block_target` FOREIGN KEY (`blocked_user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

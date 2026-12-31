CREATE TABLE IF NOT EXISTS `user_privacy_setting` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL,
    `show_online_status` TINYINT(1) NOT NULL DEFAULT 1,
    `show_last_active_time` TINYINT(1) NOT NULL DEFAULT 1,
    `allow_stranger_match` TINYINT(1) NOT NULL DEFAULT 1,
    `allow_stranger_message` TINYINT(1) NOT NULL DEFAULT 0,
    `allow_team_invite` TINYINT(1) NOT NULL DEFAULT 1,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_privacy_user` (`user_id`),
    CONSTRAINT `fk_privacy_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

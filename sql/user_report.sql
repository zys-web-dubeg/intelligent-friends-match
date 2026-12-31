CREATE TABLE IF NOT EXISTS `user_report` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `reporter_id` BIGINT NOT NULL,
    `reported_user_id` BIGINT NOT NULL,
    `report_type` VARCHAR(30) NOT NULL,
    `description` VARCHAR(1000) NOT NULL,
    `status` VARCHAR(20) NOT NULL DEFAULT 'pending',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_reporter_created` (`reporter_id`, `create_time`),
    KEY `idx_report_status` (`status`, `create_time`),
    KEY `idx_reported_user` (`reported_user_id`),
    CONSTRAINT `fk_user_report_owner` FOREIGN KEY (`reporter_id`) REFERENCES `sys_user` (`id`),
    CONSTRAINT `fk_user_report_target` FOREIGN KEY (`reported_user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `friend_group` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `owner_id` BIGINT NOT NULL,
    `name` VARCHAR(20) NOT NULL,
    `sort_order` INT NOT NULL DEFAULT 0,
    `is_default` TINYINT(1) NOT NULL DEFAULT 0,
    `default_key` VARCHAR(20) DEFAULT NULL,
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_friend_group_owner_name` (`owner_id`, `name`),
    UNIQUE KEY `uk_friend_group_owner_default` (`owner_id`, `default_key`),
    UNIQUE KEY `uk_friend_group_id_owner` (`id`, `owner_id`),
    CONSTRAINT `fk_friend_group_owner` FOREIGN KEY (`owner_id`)
        REFERENCES `sys_user` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

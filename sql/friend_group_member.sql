CREATE TABLE IF NOT EXISTS `friend_group_member` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `owner_id` BIGINT NOT NULL,
    `group_id` BIGINT NOT NULL,
    `relation_id` BIGINT NOT NULL,
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_friend_group_member_group_relation` (`group_id`, `relation_id`),
    KEY `idx_friend_group_member_owner_relation` (`owner_id`, `relation_id`),
    KEY `idx_friend_group_member_group_owner` (`group_id`, `owner_id`),
    KEY `idx_friend_group_member_relation` (`relation_id`),
    CONSTRAINT `fk_friend_group_member_group_owner` FOREIGN KEY (`group_id`, `owner_id`)
        REFERENCES `friend_group` (`id`, `owner_id`) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT `fk_friend_group_member_relation` FOREIGN KEY (`relation_id`)
        REFERENCES `pair_relation` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

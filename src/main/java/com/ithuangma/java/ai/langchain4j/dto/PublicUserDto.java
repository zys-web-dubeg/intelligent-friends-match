package com.ithuangma.java.ai.langchain4j.dto;

import java.time.OffsetDateTime;

public record PublicUserDto(Long id, String username, String onlineStatus, OffsetDateTime lastActiveTime) {
}

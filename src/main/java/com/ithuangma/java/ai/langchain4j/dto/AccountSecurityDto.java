package com.ithuangma.java.ai.langchain4j.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

public record AccountSecurityDto(String username, LocalDateTime lastActiveTime, String accountStatus) {
    @Getter
    @Setter
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PasswordRequest {
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String currentPassword;
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String newPassword;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DeactivateRequest {
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String currentPassword;
        private String confirmation;
    }
}

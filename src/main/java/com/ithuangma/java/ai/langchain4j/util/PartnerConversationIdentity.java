package com.ithuangma.java.ai.langchain4j.util;

import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;

public final class PartnerConversationIdentity {
    private PartnerConversationIdentity() {
    }

    public static String memoryId(Long userId, Long conversationId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.NOT_LOGIN);
        }
        if (conversationId == null || conversationId < 0) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "会话ID无效");
        }
        return "partner:" + userId + ":" + conversationId;
    }

    public static Long userId(String memoryId) {
        if (memoryId == null || !memoryId.matches("partner:[1-9][0-9]{0,18}:(0|[1-9][0-9]{0,18})")) {
            throw new BusinessException(ErrorCode.NO_AUTH, "无法确定当前对话用户");
        }
        try {
            String[] components = memoryId.split(":", 3);
            Long currentUserId = Long.valueOf(components[1]);
            Long conversationId = Long.valueOf(components[2]);
            if (!memoryId.equals(memoryId(currentUserId, conversationId))) {
                throw new BusinessException(ErrorCode.NO_AUTH, "会话身份无效");
            }
            return currentUserId;
        } catch (NumberFormatException exception) {
            throw new BusinessException(ErrorCode.NO_AUTH, "对话用户ID无效");
        }
    }
}

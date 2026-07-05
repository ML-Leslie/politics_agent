package com.leslie.modules.chat.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 会话详情（含消息列表）
 */
public record ConversationDetail(
        String conversationId,
        String title,
        List<MessageItem> messages,
        LocalDateTime createdAt
) {
    public record MessageItem(
            String role,
            String content,
            LocalDateTime createdAt
    ) {
        public static MessageItem from(ConversationMessageEntity entity) {
            return new MessageItem(entity.getRole(), entity.getContent(), entity.getCreatedAt());
        }
    }
}

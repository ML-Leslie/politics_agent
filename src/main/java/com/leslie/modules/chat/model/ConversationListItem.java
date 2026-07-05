package com.leslie.modules.chat.model;

import java.time.LocalDateTime;

/**
 * 会话列表项（前端侧边栏用）
 */
public record ConversationListItem(
        String conversationId,
        String title,
        Integer messageCount,
        LocalDateTime updatedAt
) {
    public static ConversationListItem from(ConversationEntity entity) {
        return new ConversationListItem(
                entity.getConversationId(),
                entity.getTitle(),
                entity.getMessageCount(),
                entity.getUpdatedAt()
        );
    }
}

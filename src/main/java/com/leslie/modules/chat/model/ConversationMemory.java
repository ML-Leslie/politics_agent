package com.leslie.modules.chat.model;

import java.util.List;
import java.util.Set;

/**
 * 长期记忆（结构化摘要），存储在 DB JSONB 中
 */
public record ConversationMemory(
        Set<String> keyEntities,         // 讨论过的关键实体（人物、组织、地点、事件）
        List<TimelineEvent> timeline,    // 提及的事件时间线
        List<String> keyConclusions,     // 已得出的重要结论
        int turnCount                    // 当前轮次
) {
    public record TimelineEvent(
            String event,      // 事件描述
            String roundKey,   // 关联的对话轮次标识
            String timestamp   // 事件发生时间（可为 null）
    ) {}
}

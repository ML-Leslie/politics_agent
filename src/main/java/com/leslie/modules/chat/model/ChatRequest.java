package com.leslie.modules.chat.model;

import jakarta.validation.constraints.NotBlank;

/**
 * 聊天请求
 *
 * @param question         用户问题
 * @param useKnowledgeBase 是否启用知识库检索
 */
public record ChatRequest(
        @NotBlank(message = "问题不能为空")
        String question,

        boolean useKnowledgeBase,

        // 会话 ID，不传则自动创建新会话
        String conversationId
) {}

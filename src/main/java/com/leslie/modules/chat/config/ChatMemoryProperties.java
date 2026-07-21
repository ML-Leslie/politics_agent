package com.leslie.modules.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 聊天记忆配置
 */
@ConfigurationProperties(prefix = "app.chat.memory")
public record ChatMemoryProperties(
        int maxContextTokens,
        double compressThreshold,
        String compressModel,
        int maxMessages,
        int compressBuffer
) {
    public ChatMemoryProperties {
        if (maxContextTokens <= 0) maxContextTokens = 3000;
        if (compressThreshold <= 0 || compressThreshold > 1) compressThreshold = 0.7;
        if (compressModel == null || compressModel.isBlank()) compressModel = "qwen-turbo";
        if (maxMessages <= 0) maxMessages = 15;
        if (compressBuffer <= 0) compressBuffer = 4;
    }
}

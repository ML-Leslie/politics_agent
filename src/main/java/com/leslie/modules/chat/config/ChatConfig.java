package com.leslie.modules.chat.config;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 聊天配置（ChatMemory 单例 Bean）
 */
@Configuration
public class ChatConfig {

    @Bean
    public ChatMemory chatMemory(ChatMemoryProperties props) {
        return MessageWindowChatMemory.builder()
                .maxMessages(props.maxMessages())
                .build();
    }
}
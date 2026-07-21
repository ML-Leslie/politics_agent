package com.leslie.modules.chat.service;

import com.leslie.modules.chat.config.ChatMemoryProperties;
import com.leslie.modules.chat.listener.MemoryCompressRabbitProducer;
import com.leslie.modules.chat.tools.DebateAgentTool;
import com.leslie.modules.chat.tools.DiscoveryAgentTool;
import com.leslie.modules.chat.tools.HybridSearchTool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 聊天 Agent 服务
 * <p>
 * 两级记忆架构：
 * - 短期：MessageChatMemoryAdvisor 滑动窗口，每次请求自动注入历史消息
 * - 长期：窗口 token ≥ maxContextTokens * compressThreshold 时异步触发压缩
 */
@Service
@Slf4j
public class ChatAgentService {

    private final HybridSearchTool searchTool;
    private final DiscoveryAgentTool discoveryAgentTool;
    private final DebateAgentTool debateAgentTool;
    private final ChatMemory chatMemory;
    private final MemoryExtractionService memoryService;
    private final MemoryCompressRabbitProducer compressProducer;
    private final ChatMemoryProperties memoryProps;
    private final MessagePersistenceService persistenceService;
    private final String systemPrompt;

    private final ChatClient chatClient;

    public ChatAgentService(ChatClient.Builder chatClientBuilder,
                            HybridSearchTool searchTool,
                            DiscoveryAgentTool discoveryAgentTool,
                            DebateAgentTool debateAgentTool,
                            ChatMemory chatMemory,
                            MemoryExtractionService memoryService,
                            MemoryCompressRabbitProducer compressProducer,
                            ChatMemoryProperties memoryProps,
                            MessagePersistenceService persistenceService,
                            @Value("classpath:prompts/orchestrator-system.st") Resource systemPromptResource) throws IOException {
        this.searchTool = searchTool;
        this.discoveryAgentTool = discoveryAgentTool;
        this.debateAgentTool = debateAgentTool;
        this.chatMemory = chatMemory;
        this.memoryService = memoryService;
        this.compressProducer = compressProducer;
        this.memoryProps = memoryProps;
        this.persistenceService = persistenceService;
        this.systemPrompt = systemPromptResource.getContentAsString(StandardCharsets.UTF_8);
        // 一次性构建 ChatClient，避免每次请求重复叠加 advisor 导致消息重复
        this.chatClient = chatClientBuilder
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build()
                )
                .build();
    }

    /**
     * 流式聊天
     *
     * @param question         用户问题
     * @param useKnowledgeBase 是否启用知识库检索
     * @param conversationId   会话 ID，null 时自动创建
     * @return 流式 AI 回复（SSE）
     */
    public Flux<String> chatStream(String question, boolean useKnowledgeBase, String conversationId) {
        if (question == null || question.isBlank()) {
            return Flux.just("问题不能为空");
        }

        String cid = (conversationId == null || conversationId.isBlank())
                ? UUID.randomUUID().toString()
                : conversationId;

        // JIT 检索：从长期记忆中加载与当前问题相关的历史结论
        String relevantMemories = memoryService.retrieveRelevantMemories(cid, question);

        // 估算窗口 token 用量，达到阈值时异步触发压缩
        checkAndTriggerCompress(cid);

        // 使用预构建的 ChatClient（advisor 在构造器中一次性设置，避免重复叠加）
        var promptSpec = chatClient.prompt()
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, cid));

        // 构建系统提示词：基础角色 + 长期记忆（如有）
        String fullSystemPrompt = relevantMemories.isEmpty()
                ? systemPrompt
                : systemPrompt + "\n\n## 历史对话中提取的长期记忆\n" + relevantMemories;
        promptSpec = promptSpec.system(fullSystemPrompt);

        if (useKnowledgeBase) {
            // Orchestrator 自主决定调用哪些工具：
            promptSpec = promptSpec.tools(searchTool, discoveryAgentTool, debateAgentTool);
            log.info("聊天模式: 启用 RAG, cid={}, question={}", cid, question);
        } else {
            promptSpec = promptSpec.tools(discoveryAgentTool, debateAgentTool);
            log.info("聊天模式: 无 RAG 对话, cid={}, question={}", cid, question);
        }

        // 打印完整提示词（调试用）
//        log.info("=== 完整提示词 DEBUG ===");
//        log.info("[System] {}", fullSystemPrompt);
//        log.info("[ChatMemory 历史消息] {} 条", chatMemory.get(cid).size());
//        chatMemory.get(cid).forEach(msg -> log.info("  - [{}] {}", msg.getMessageType(), msg.getText()));
//        log.info("[Current User] {}", question);
//        log.info("=== DEBUG END ===");

        // 持久化用户消息（在流式开始前）
        persistenceService.saveUserMessage(cid, question);

        // 流式输出，结束后自动持久化 AI 回复
        Flux<String> aiStream = promptSpec
                .user(question)
                .stream()
                .content()
                .onErrorResume(e -> {
                    log.error("聊天流式输出失败: {}", e.getMessage(), e);
                    return Flux.just("【错误】服务暂时不可用，请稍后重试。");
                });

        return persistenceService.wrapAndPersist(cid, aiStream);
    }

    /**
     * 检查窗口用量，满足以下任一条件时异步触发压缩：
     * <ul>
     * <li>DB 估算 token ≥ maxContextTokens * compressThreshold</li>
     * <li>ChatMemory 消息数 ≥ maxMessages - compressBuffer（避免窗口滑动丢消息）</li>
     * </ul>
     */
    private void checkAndTriggerCompress(String conversationId) {
        int estimatedTokens = estimateTokens(conversationId);
        int tokenThreshold = (int) (memoryProps.maxContextTokens() * memoryProps.compressThreshold());
        int msgCount = chatMemory.get(conversationId).size();
        int windowThreshold = memoryProps.maxMessages() - memoryProps.compressBuffer();

        log.info("会话 {} token={}, msgCount={}, token阈值={}, 窗口阈值={}",
                conversationId, estimatedTokens, msgCount, tokenThreshold, windowThreshold);

        boolean tokenTrigger = estimatedTokens >= tokenThreshold;
        boolean windowTrigger = msgCount >= windowThreshold;

        if (tokenTrigger || windowTrigger) {
            String reason = tokenTrigger ? "token超阈值" : "消息数接近窗口上限";
            log.info("会话 {} 触发异步压缩: {} (token={}, msgCount={})", conversationId, reason, estimatedTokens, msgCount);
            compressProducer.sendCompressTask(conversationId);
        }
    }

    /**
     * 估算窗口 token 用量：从 ChatMemory 统计消息总字符数
     * <p>
     * 中文约 2 字符/token。直接用 ChatMemory 估算更准确，
     * 因为窗口能反映实际注入提示词的消息量（压缩后旧消息被长期记忆替代）。
     */
    private int estimateTokens(String conversationId) {
        var messages = chatMemory.get(conversationId);
        return messages.stream()
                .mapToInt(m -> m.getText().length() / 2)
                .sum();
    }
}

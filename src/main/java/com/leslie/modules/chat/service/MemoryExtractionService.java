package com.leslie.modules.chat.service;

import com.leslie.modules.chat.config.ChatMemoryProperties;
import com.leslie.modules.chat.model.ConversationMemory;
import com.leslie.modules.chat.model.ConversationMemoryEntity;
import com.leslie.modules.chat.service.reposityService.ConversationMemoryRepositoryService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 长期记忆服务 — 提取、合并、JIT 检索
 */
@Service
@Slf4j
public class MemoryExtractionService {

    private static final String EXTRACTION_PROMPT = """
            从以下对话中提取关键信息，只返回 JSON（不要 markdown 代码块）：
            {
              "keyEntities": ["实体1", "实体2"],
              "timeline": [{"event": "事件描述", "roundKey": "本轮", "timestamp": null}],
              "keyConclusions": ["用户与AI达成的结论1", "结论2"]
            }
            只提取事实，不要编造。没有的信息返回空数组。""";

    private final ChatClient.Builder chatClientBuilder;
    private final ChatMemory chatMemory;
    private final ConversationMemoryRepositoryService memoryRepo;
    private final ChatMemoryProperties memoryProps;
    private final ObjectMapper objectMapper;

    public MemoryExtractionService(ChatClient.Builder chatClientBuilder,
                                   ChatMemory chatMemory,
                                   ConversationMemoryRepositoryService memoryRepo,
                                   ChatMemoryProperties memoryProps) {
        this.chatClientBuilder = chatClientBuilder;
        this.chatMemory = chatMemory;
        this.memoryRepo = memoryRepo;
        this.memoryProps = memoryProps;
        this.objectMapper = new ObjectMapper();
    }

    /**
     * JIT 检索：根据当前问题匹配相关历史记忆
     *
     * @return 格式化的历史结论文本，无关联时返回空字符串
     */
    public String retrieveRelevantMemories(String conversationId, String currentQuestion) {
        var memory = memoryRepo.findByConversationId(conversationId);
        if (memory.isEmpty() || memory.get().getEntities().isEmpty()) {
            return "";
        }

        // 用 HanLP 提取当前问题的关键词
        List<String> queryKeywords = extractQueryKeywords(currentQuestion);
        if (queryKeywords.isEmpty()) {
            return "";
        }

        // 实体交集匹配
        Set<String> storedEntities = memory.get().getEntities();
        Set<String> matchedEntities = storedEntities.stream()
                .filter(entity -> queryKeywords.stream()
                        .anyMatch(kw -> entity.contains(kw) || kw.contains(entity)))
                .collect(Collectors.toSet());

        if (matchedEntities.isEmpty()) {
            log.debug("长期记忆实体不匹配，跳过加载: question={}", currentQuestion);
            return "";
        }

        log.info("长期记忆匹配: entities={}, 命中={}", matchedEntities, matchedEntities.size());
        return formatMemoryContext(memory.get(), matchedEntities);
    }

    /**
     * 压缩滑动窗口中的消息为结构化记忆
     */
    public void compressAndStore(String conversationId) {
        List<Message> messages = chatMemory.get(conversationId);
        if (messages.isEmpty()) {
            return;
        }

        log.info("开始压缩长期记忆: conversationId={}, 消息数={}", conversationId, messages.size());

        // 格式化为对话文本
        String transcript = messages.stream()
                .map(m -> m.getMessageType() + ": " + m.getText())
                .collect(Collectors.joining("\n"));

        // 用压缩专用模型提取
        String extractionResult = chatClientBuilder.build().prompt()
                .system(EXTRACTION_PROMPT)
                .user(transcript)
                .options(org.springframework.ai.openai.OpenAiChatOptions.builder()
                        .model(memoryProps.compressModel())
                        .build())
                .call()
                .content();

        // 解析 JSON
        ConversationMemory newMemory = parseMemoryJson(extractionResult);
        if (newMemory == null) {
            log.warn("长期记忆 JSON 解析失败，跳过保存");
            // TODO: 失败怎么处理
            return;
        }

        // 合并保存
        saveMemory(conversationId, newMemory);

        // 清空窗口旧消息，保留最后 2 条衔接
        clearWindowExceptLast(conversationId, 2);
        log.info("长期记忆压缩完成: conversationId={}, entities={}, conclusions={}",
                conversationId, newMemory.keyEntities().size(), newMemory.keyConclusions().size());
    }

    private void saveMemory(String conversationId, ConversationMemory newMemory) {
        var existing = memoryRepo.findByConversationId(conversationId);
        if (existing.isPresent()) {
            var entity = existing.get();
            // 合并：entities 并集，conclusions 追加，timeline 追加
            Set<String> mergedEntities = new HashSet<>(entity.getEntities());
            mergedEntities.addAll(newMemory.keyEntities());
            entity.setEntities(mergedEntities);

            List<String> mergedConclusions = new ArrayList<>(entity.getConclusions());
            mergedConclusions.addAll(newMemory.keyConclusions());
            entity.setConclusions(mergedConclusions);

            List<ConversationMemory.TimelineEvent> mergedTimeline = new ArrayList<>(entity.getTimeline());
            mergedTimeline.addAll(newMemory.timeline());
            entity.setTimeline(mergedTimeline);

            entity.setTurnCount(entity.getTurnCount() + 1);
            memoryRepo.updateById(entity);
        } else {
            ConversationMemoryEntity entity = new ConversationMemoryEntity();
            entity.setConversationId(conversationId);
            entity.setEntities(newMemory.keyEntities());
            entity.setConclusions(newMemory.keyConclusions());
            entity.setTimeline(newMemory.timeline());
            entity.setTurnCount(1);
            memoryRepo.save(entity);
        }
    }

    private void clearWindowExceptLast(String conversationId, int keepLast) {
        List<Message> messages = chatMemory.get(conversationId);
        if (messages.size() <= keepLast) {
            return;
        }
        // InMemoryChatMemory 不支持逐条删除，用 clear + 重新添加尾部消息
        List<Message> toKeep = messages.subList(messages.size() - keepLast, messages.size());
        chatMemory.clear(conversationId);
        chatMemory.add(conversationId, toKeep);
    }

    /**
     * 用 HanLP TextRank 提取查询关键词
     */
    private List<String> extractQueryKeywords(String query) {
        if (query == null || query.trim().length() < 2) {
            return List.of();
        }
        try {
            return com.hankcs.hanlp.HanLP.extractKeyword(query.trim(), 5);
        } catch (Exception e) {
            log.warn("关键词提取失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 解析 LLM 返回的 JSON
     */
    private ConversationMemory parseMemoryJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            String cleaned = json.trim();
            // 去掉可能的 markdown 代码块标记
            if (cleaned.startsWith("```")) {
                cleaned = cleaned.replaceAll("```[a-z]*\\n?", "").replaceAll("```", "").trim();
            }
            @SuppressWarnings("unchecked")
            var map = objectMapper.readValue(cleaned, Map.class);

            @SuppressWarnings("unchecked")
            Set<String> entities = new HashSet<>((List<String>) map.getOrDefault("keyEntities", List.of()));

            @SuppressWarnings("unchecked")
            List<Map<String, String>> timelineRaw = (List<Map<String, String>>) map.getOrDefault("timeline", List.of());
            List<ConversationMemory.TimelineEvent> timeline = timelineRaw.stream()
                    .map(t -> new ConversationMemory.TimelineEvent(
                            t.getOrDefault("event", ""),
                            t.getOrDefault("roundKey", ""),
                            t.getOrDefault("timestamp", null)
                    ))
                    .toList();

            @SuppressWarnings("unchecked")
            List<String> conclusions = (List<String>) map.getOrDefault("keyConclusions", List.of());

            return new ConversationMemory(entities, timeline, conclusions, 1);
        } catch (Exception e) {
            log.warn("长期记忆 JSON 解析失败: {}", e.getMessage());
            return null;
        }
    }

    private String formatMemoryContext(ConversationMemoryEntity memory, Set<String> matchedEntities) {
        StringBuilder sb = new StringBuilder("以下是之前讨论中与当前话题相关的结论和背景：\n");
        if (!memory.getConclusions().isEmpty()) {
            sb.append("已得出的结论：\n");
            for (String c : memory.getConclusions()) {
                sb.append("- ").append(c).append("\n");
            }
        }
        if (!memory.getTimeline().isEmpty()) {
            sb.append("相关事件时间线：\n");
            for (var e : memory.getTimeline()) {
                sb.append("- ").append(e.event()).append("\n");
            }
        }
        return sb.toString();
    }
}

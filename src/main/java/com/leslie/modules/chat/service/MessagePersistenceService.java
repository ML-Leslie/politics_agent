package com.leslie.modules.chat.service;

import com.leslie.modules.chat.model.ConversationEntity;
import com.leslie.modules.chat.model.ConversationMessageEntity;
import com.leslie.modules.chat.service.reposityService.ConversationMessageRepositoryService;
import com.leslie.modules.chat.service.reposityService.ConversationRepositoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

/**
 * 消息持久化服务
 * <p>
 * 将用户问题和 AI 回复写入 conversation_messages 表，
 * 同时维护 conversations 表的元数据（标题、消息数）。
 * AI 回复通过 Reactor 副作用操作符在流式输出过程中收集，完成后异步落库。
 */
@Service
@Slf4j
public class MessagePersistenceService {

    /** 会话标题最大长度（从首条用户消息截断） */
    private static final int TITLE_MAX_LENGTH = 50;

    private final ConversationRepositoryService conversationRepo;
    private final ConversationMessageRepositoryService messageRepo;

    public MessagePersistenceService(ConversationRepositoryService conversationRepo,
                                      ConversationMessageRepositoryService messageRepo) {
        this.conversationRepo = conversationRepo;
        this.messageRepo = messageRepo;
    }

    /**
     * 保存用户消息，同时维护会话元数据（标题、消息数）
     */
    public void saveUserMessage(String conversationId, String question) {
        // 保存用户消息
        ConversationMessageEntity msg = new ConversationMessageEntity();
        msg.setConversationId(conversationId);
        msg.setRole("user");
        msg.setContent(question);
        messageRepo.save(msg);

        // 维护会话元数据
        var existing = conversationRepo.findByConversationId(conversationId);
        if (existing.isPresent()) {
            ConversationEntity conv = existing.get();
            conv.setMessageCount(conv.getMessageCount() + 1);
            conversationRepo.updateById(conv);
        } else {
            ConversationEntity conv = new ConversationEntity();
            conv.setConversationId(conversationId);
            conv.setTitle(truncateTitle(question));
            conv.setMessageCount(1);
            conversationRepo.save(conv);
        }

        log.debug("用户消息已持久化: conversationId={}", conversationId);
    }

    /**
     * 包装流式 Flux，在流完成时持久化 AI 回复
     * <p>
     * 用户消息已经通过 saveUserMessage 提前保存，
     * 这里只负责收集流式输出的 AI 回复并在完成后落库。
     */
    public Flux<String> wrapAndPersist(String conversationId, Flux<String> aiStream) {
        StringBuilder fullResponse = new StringBuilder();

        return aiStream
                .doOnNext(fullResponse::append)
                .doOnComplete(() -> {
                    String content = fullResponse.toString();
                    if (!content.isEmpty()) {
                        saveAssistantMessage(conversationId, content);
                        log.debug("AI 回复已持久化: conversationId={}, length={}", conversationId, content.length());
                    }
                })
                .doOnError(e -> {
                    String content = fullResponse.toString();
                    if (!content.isEmpty()) {
                        saveAssistantMessage(conversationId, content + "\n\n[回复因错误中断]");
                    }
                    log.error("流式输出出错，已保存部分回复: conversationId={}", conversationId, e);
                });
    }

    private void saveAssistantMessage(String conversationId, String content) {
        ConversationMessageEntity msg = new ConversationMessageEntity();
        msg.setConversationId(conversationId);
        msg.setRole("assistant");
        msg.setContent(content);
        messageRepo.save(msg);

        // 更新消息计数
        conversationRepo.findByConversationId(conversationId).ifPresent(conv -> {
            conv.setMessageCount(conv.getMessageCount() + 1);
            conversationRepo.updateById(conv);
        });
    }

    // TODO : 标题 AI 总结
    private String truncateTitle(String question) {
        if (question == null || question.isBlank()) {
            return "新对话";
        }
        return question.length() > TITLE_MAX_LENGTH
                ? question.substring(0, TITLE_MAX_LENGTH) + "…"
                : question;
    }
}

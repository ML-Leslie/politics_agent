package com.leslie.modules.chat;

import com.leslie.common.result.Result;
import com.leslie.modules.chat.model.ConversationDetail;
import com.leslie.modules.chat.model.ConversationListItem;
import com.leslie.modules.chat.service.reposityService.ConversationMemoryRepositoryService;
import com.leslie.modules.chat.service.reposityService.ConversationMessageRepositoryService;
import com.leslie.modules.chat.service.reposityService.ConversationRepositoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 会话历史控制器 — 前端展示对话列表和消息详情
 */
@Slf4j
@RestController
@RequestMapping("/api/chat/conversations")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationRepositoryService conversationRepo;
    private final ConversationMessageRepositoryService messageRepo;
    private final ConversationMemoryRepositoryService memoryRepo;
    private final ChatMemory chatMemory;

    /**
     * 会话列表（侧边栏）
     */
    @GetMapping
    public Result<List<ConversationListItem>> listConversations() {
        List<ConversationListItem> list = conversationRepo.findAllOrderByUpdatedAt()
                .stream()
                .map(ConversationListItem::from)
                .toList();
        return Result.success(list);
    }

    /**
     * 会话详情（含消息列表）
     */
    @GetMapping("/{conversationId}")
    public Result<ConversationDetail> getConversation(@PathVariable String conversationId) {
        var conv = conversationRepo.findByConversationId(conversationId);
        if (conv.isEmpty()) {
            return Result.error(404, "会话不存在");
        }

        List<ConversationDetail.MessageItem> messages = messageRepo.findByConversationId(conversationId)
                .stream()
                .map(ConversationDetail.MessageItem::from)
                .toList();

        return Result.success(new ConversationDetail(
                conv.get().getConversationId(),
                conv.get().getTitle(),
                messages,
                conv.get().getCreatedAt()
        ));
    }

    /**
     * 删除会话 — 同时清除三层记忆
     */
    @DeleteMapping("/{conversationId}")
    public Result<Void> deleteConversation(@PathVariable String conversationId) {
        var conv = conversationRepo.findByConversationId(conversationId);
        if (conv.isEmpty()) {
            return Result.error(404, "会话不存在");
        }

        // 1. 原始消息（前端展示层）
        messageRepo.deleteByConversationId(conversationId);

        // 2. 长期记忆（LLM 压缩摘要层）
        memoryRepo.deleteByConversationId(conversationId);

        // 3. 短期记忆（内存滑动窗口层）
        chatMemory.clear(conversationId);

        // 4. 会话元数据
        conversationRepo.removeById(conv.get().getId());

        log.info("已删除会话三层记忆: conversationId={}", conversationId);
        return Result.success();
    }
}

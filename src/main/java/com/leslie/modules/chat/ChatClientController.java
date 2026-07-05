package com.leslie.modules.chat;

import com.leslie.modules.chat.model.ChatRequest;
import com.leslie.modules.chat.service.ChatAgentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * 聊天对话控制器
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class ChatClientController {

    private final ChatAgentService chatAgentService;

    /**
     * 流式聊天接口（支持工具调用检索知识库）
     *
     * @param request 聊天请求（问题 + 是否启用知识库）
     * @return 流式 AI 回复（SSE 格式）
     */
    @PostMapping(value = "/api/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> chatStream(@Valid @RequestBody ChatRequest request) {
        log.debug("收到聊天请求: question={}, useKnowledgeBase={}, conversationId={}",
                request.question(), request.useKnowledgeBase(), request.conversationId());
        return chatAgentService.chatStream(
                request.question(),
                request.useKnowledgeBase(),
                request.conversationId()
        );
    }
}

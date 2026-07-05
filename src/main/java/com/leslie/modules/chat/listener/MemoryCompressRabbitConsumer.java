package com.leslie.modules.chat.listener;

import com.leslie.common.async.AbstractRabbitMQConsumer;
import com.leslie.common.constant.RabbitMQConstants;
import com.leslie.common.model.CompressPayload;
import com.leslie.modules.chat.service.MemoryExtractionService;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/**
 * 长期记忆压缩任务消费者
 * <p>
 * 异步执行 LLM 压缩，不阻塞主对话流。
 * 最大重试 3 次，失败后仅记日志（压缩失败不影响对话继续）。
 */
@Service
@Slf4j
public class MemoryCompressRabbitConsumer extends AbstractRabbitMQConsumer<CompressPayload> {

    private final MemoryExtractionService memoryExtractionService;

    protected MemoryCompressRabbitConsumer(RabbitTemplate rabbitTemplate,
                                           MemoryExtractionService memoryExtractionService) {
        super(rabbitTemplate);
        this.memoryExtractionService = memoryExtractionService;
    }

    @RabbitListener(queues = RabbitMQConstants.MEMORY_COMPRESS_QUEUE, ackMode = "MANUAL")
    public void onMessage(CompressPayload payload, Message message, Channel channel) {
        super.handleMessage(payload, message, channel);
    }

    @Override
    protected String taskDisplayName() {
        return "长期记忆压缩";
    }

    @Override
    protected String payloadIdentifier(CompressPayload payload) {
        return "conversationId=" + payload.conversationId();
    }

    @Override
    protected void markProcessing(CompressPayload payload) {
        log.info("开始压缩长期记忆: conversationId={}", payload.conversationId());
    }

    @Override
    protected void processBusiness(CompressPayload payload) {
        memoryExtractionService.compressAndStore(payload.conversationId());
    }

    @Override
    protected void markCompleted(CompressPayload payload) {
        log.info("长期记忆压缩完成: conversationId={}", payload.conversationId());
    }

    @Override
    protected void markFailed(CompressPayload payload, String error) {
        log.warn("长期记忆压缩失败: conversationId={}, error={}", payload.conversationId(), error);
    }

    @Override
    protected void retryMessage(CompressPayload payload, int retryCount) {
        rabbitTemplate.convertAndSend(
                RabbitMQConstants.MEMORY_COMPRESS_EXCHANGE,
                RabbitMQConstants.MEMORY_COMPRESS_ROUTING_KEY,
                payload,
                msg -> {
                    msg.getMessageProperties().setHeader("x-retry-count", retryCount);
                    return msg;
                });
        log.info("压缩任务已触发重试: conversationId={}, retryCount={}", payload.conversationId(), retryCount);
    }
}

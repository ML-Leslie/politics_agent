package com.leslie.modules.chat.listener;

import com.leslie.common.async.AbstractRabbitMQProducer;
import com.leslie.common.constant.RabbitMQConstants;
import com.leslie.common.model.CompressPayload;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * 长期记忆压缩任务生产者
 * <p>
 * 当对话上下文 token 用量达到阈值时，发送异步压缩任务。
 * 发后即忘，不阻塞对话流。
 */
@Component
@Slf4j
public class MemoryCompressRabbitProducer extends AbstractRabbitMQProducer<CompressPayload> {

    protected MemoryCompressRabbitProducer(RabbitTemplate rabbitTemplate) {
        super(rabbitTemplate);
    }

    /**
     * 发送压缩任务
     */
    public void sendCompressTask(String conversationId) {
        sendTask(new CompressPayload(conversationId));
    }

    @Override
    protected String taskDisplayName() {
        return "长期记忆压缩";
    }

    @Override
    protected String getExchange() {
        return RabbitMQConstants.MEMORY_COMPRESS_EXCHANGE;
    }

    @Override
    protected String getRoutingKey() {
        return RabbitMQConstants.MEMORY_COMPRESS_ROUTING_KEY;
    }

    @Override
    protected String payloadIdentifier(CompressPayload payload) {
        return "conversationId=" + payload.conversationId();
    }

    @Override
    protected void onSendFailed(CompressPayload payload, String error) {
        log.warn("长期记忆压缩任务发送失败: conversationId={}, error={}",
                payload.conversationId(), error);
    }
}

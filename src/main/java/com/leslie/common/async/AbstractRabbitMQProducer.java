package com.leslie.common.async;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

/**
 * RabbitMQ 生产者模板基类。
 * 统一消息发送骨架、序列化与失败处理逻辑。
 */
@Slf4j
public abstract class AbstractRabbitMQProducer<T> {

    protected final RabbitTemplate rabbitTemplate;

    protected AbstractRabbitMQProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * 发送任务消息
     */
    protected void sendTask(T payload) {
        try {
            rabbitTemplate.convertAndSend(getExchange(), getRoutingKey(), payload, message -> {
                // 设置初始重试次数，配合消费者基类中的重试逻辑
                message.getMessageProperties().setHeader("x-retry-count", 0);
                return message;
            });
            log.info("{}任务已发送到RabbitMQ: {}", taskDisplayName(), payloadIdentifier(payload));
        } catch (AmqpException e) {
            log.error("发送{}任务失败: {}, error={}", taskDisplayName(), payloadIdentifier(payload), e.getMessage(), e);
            onSendFailed(payload, "任务入队失败: " + e.getMessage());
        }
    }

    protected String truncateError(String error) {
        if (error == null) {
            return null;
        }
        return error.length() > 500 ? error.substring(0, 500) : error;
    }

    protected abstract String taskDisplayName();

    protected abstract String getExchange();

    protected abstract String getRoutingKey();

    protected abstract String payloadIdentifier(T payload);

    protected abstract void onSendFailed(T payload, String error);
}
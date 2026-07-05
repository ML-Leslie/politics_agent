package com.leslie.common.async;

import com.leslie.common.constant.RabbitMQConstants;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.io.IOException;

/**
 * RabbitMQ 消费者模板基类。
 * <p>
 * 将消息解析、生命周期流转、ACK 与重试收敛到统一模板。
 * 子类只需在特定方法上打上 @RabbitListener 注解并调用基类的 handleMessage 即可。
 */
@Slf4j
public abstract class AbstractRabbitMQConsumer<T> {

    protected final RabbitTemplate rabbitTemplate;

    protected AbstractRabbitMQConsumer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * 子类的 @RabbitListener 监听方法需要调用此核心逻辑。
     * <p>
     * payload 由 Spring AMQP 的 MessageConverter 自动反序列化，
     * 子类只需在 @RabbitListener 方法参数中声明目标类型即可。
     */
    protected void handleMessage(T payload, Message message, Channel channel) {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        if (payload == null) {
            ackMessage(channel, deliveryTag);
            return;
        }

        int retryCount = parseRetryCount(message);
        log.info("开始处理{}任务: {}, deliveryTag={}, retryCount={}",
                taskDisplayName(), payloadIdentifier(payload), deliveryTag, retryCount);

        try {
            markProcessing(payload);
            processBusiness(payload);
            markCompleted(payload);

            // 业务成功，手动 ACK
            ackMessage(channel, deliveryTag);
            log.info("{}任务完成: {}", taskDisplayName(), payloadIdentifier(payload));

        } catch (Exception e) {
            log.error("{}任务失败: {}, error={}", taskDisplayName(), payloadIdentifier(payload), e.getMessage(), e);
            handleFailure(payload, message, channel, deliveryTag, retryCount, e);
        }
    }

    /**
     * 失败处理逻辑：控制重试或标记最终失败
     */
    private void handleFailure(T payload, Message message, Channel channel, long deliveryTag, int retryCount, Exception e) {
        if (retryCount < RabbitMQConstants.MAX_RETRY_COUNT) {
            // 通过 rabbitTemplate 重新发送消息到原队列，并携带递增的 retryCount
            retryMessage(payload, retryCount + 1);
            // 已经重新发送，当前这条消息可以 ACK 掉
            ackMessage(channel, deliveryTag);
        } else {
            // 超过重试次数，落库标记为失败
            try {
                markFailed(payload, truncateError(
                        taskDisplayName() + "失败(已重试" + retryCount + "次): " + e.getMessage()
                ));
            } catch (Exception markFailedEx) {
                log.error("标记任务失败状态时发生异常，消息将被丢弃: payload={}, error={}",
                        payloadIdentifier(payload), markFailedEx.getMessage(), markFailedEx);
            }
            // 无论 markFailed 是否成功，都要 ACK 消息，避免死循环
            ackMessage(channel, deliveryTag);
        }
    }

    private int parseRetryCount(Message message) {
        Integer count = message.getMessageProperties().getHeader(RabbitMQConstants.HEADER_RETRY_COUNT);
        return count == null ? 0 : count;
    }

    protected String truncateError(String error) {
        if (error == null) return null;
        return error.length() > 500 ? error.substring(0, 500) : error;
    }

    private void ackMessage(Channel channel, long deliveryTag) {
        try {
            // basicAck(deliveryTag, multiple: false)
            channel.basicAck(deliveryTag, false);
        } catch (IOException e) {
            log.error("确认消息(ACK)失败: deliveryTag={}, error={}", deliveryTag, e.getMessage(), e);
        }
    }

    // ================== 需要子类实现的模板方法 ==================

    protected abstract String taskDisplayName();

    protected abstract String payloadIdentifier(T payload);

    protected abstract void markProcessing(T payload);

    protected abstract void processBusiness(T payload);

    protected abstract void markCompleted(T payload);

    protected abstract void markFailed(T payload, String error);

    protected abstract void retryMessage(T payload, int retryCount);
}
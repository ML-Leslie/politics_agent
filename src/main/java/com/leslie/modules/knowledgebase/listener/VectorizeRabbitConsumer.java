package com.leslie.modules.knowledgebase.listener;

import com.leslie.common.async.AbstractRabbitMQConsumer;
import com.leslie.common.constant.RabbitMQConstants;
import com.leslie.common.model.AnalyzeTaskPayload;
import com.leslie.common.model.VectorizePayload;
import com.leslie.modules.knowledgebase.model.VectorStatus;
import com.leslie.modules.knowledgebase.service.KnowledgeBaseVectorService;
import com.leslie.modules.knowledgebase.service.repositoryService.KnowledgeBaseRepositoryService;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class VectorizeRabbitConsumer extends AbstractRabbitMQConsumer<VectorizePayload> {

    private final KnowledgeBaseRepositoryService knowledgeBaseRepository;
    private final KnowledgeBaseVectorService vectorService;

    protected VectorizeRabbitConsumer(RabbitTemplate rabbitTemplate, KnowledgeBaseRepositoryService knowledgeBaseRepository, KnowledgeBaseVectorService vectorService) {
        super(rabbitTemplate);
        this.knowledgeBaseRepository = knowledgeBaseRepository;
        this.vectorService = vectorService;
    }

    @RabbitListener(queues = RabbitMQConstants.RAG_ANALYZE_QUEUE, ackMode = "MANUAL")
    public void onMessage(VectorizePayload payload, Message message, Channel channel) {
        super.handleMessage(payload, message, channel);
    }

    @Override
    protected String taskDisplayName() {
        return "知识库";
    }

    @Override
    protected String payloadIdentifier(VectorizePayload payload) {
        return "kbId=" + payload.kbId();
    }

    @Override
    protected void markProcessing(VectorizePayload payload) {
        updateVectorStatus(payload.kbId(), VectorStatus.PROCESSING, null);
    }

    @Override
    protected void processBusiness(VectorizePayload payload) {
        vectorService.vectorizeAndStore(payload.kbId(), payload.content());
    }

    @Override
    protected void markCompleted(VectorizePayload payload) {
        updateVectorStatus(payload.kbId(), VectorStatus.COMPLETED, null);
    }

    @Override
    protected void markFailed(VectorizePayload payload, String error) {
        updateVectorStatus(payload.kbId(), VectorStatus.FAILED, error);
    }

    @Override
    protected void retryMessage(VectorizePayload payload, int retryCount) {
        rabbitTemplate.convertAndSend(
                RabbitMQConstants.RAG_EXCHANGE,
                RabbitMQConstants.RAG_ROUTING_KEY,
                payload,
                msg -> {
                    msg.getMessageProperties().setHeader("x-retry-count", retryCount);
                    return msg;
                });
        log.info("任务已触发重试, materialId={}, retryCount={}", payload.kbId(), retryCount);
    }

    /**
     * 更新向量化状态
     */
    private void updateVectorStatus(Long kbId, VectorStatus status, String error) {
        try {
            knowledgeBaseRepository.findById(kbId).ifPresent(kb -> {
                kb.setVectorStatus(status);
                kb.setVectorError(error);
                knowledgeBaseRepository.updateById(kb);
                log.debug("向量化状态已更新: kbId={}, status={}", kbId, status);
            });
        } catch (Exception e) {
            log.error("更新向量化状态失败: kbId={}, status={}, error={}", kbId, status, e.getMessage(), e);
        }
    }
}

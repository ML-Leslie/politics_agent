package com.leslie.modules.knowledgebase.listener;

import com.leslie.common.async.AbstractRabbitMQProducer;
import com.leslie.common.constant.RabbitMQConstants;
import com.leslie.common.model.AnalyzeTaskPayload;
import com.leslie.common.model.VectorizePayload;
import com.leslie.modules.knowledgebase.model.VectorStatus;
import com.leslie.modules.knowledgebase.service.repositoryService.KnowledgeBaseRepositoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class VectorizeRabbitProducer extends AbstractRabbitMQProducer<VectorizePayload> {

    private final KnowledgeBaseRepositoryService kbRepository;

    protected VectorizeRabbitProducer(RabbitTemplate rabbitTemplate, KnowledgeBaseRepositoryService kbRepository) {
        super(rabbitTemplate);
        this.kbRepository = kbRepository;
    }

    /**
     * 发送分析任务到 RabbitMQ
     *
     * @param kbId 材料ID
     * @param content  材料内容
     */
    public void sendVectorizeTask(Long kbId, String content) {
        sendTask(new VectorizePayload(kbId, content));
    }

    @Override
    protected String taskDisplayName() {
        return "知识库";
    }

    @Override
    protected String getExchange() {
        return RabbitMQConstants.RAG_EXCHANGE;
    }

    @Override
    protected String getRoutingKey() {
        return RabbitMQConstants.RAG_ROUTING_KEY;
    }

    @Override
    protected String payloadIdentifier(VectorizePayload payload) {
        return "kbId=" + payload.kbId();
    }

    @Override
    protected void onSendFailed(VectorizePayload payload, String error) {
        updateAnalyzeStatus(payload.kbId(), VectorStatus.FAILED, truncateError(error));
    }

    /**
     * 更新分析状态
     */
    private void updateAnalyzeStatus(Long kbId, VectorStatus status, String error) {
        kbRepository.findById(kbId).ifPresentOrElse(kb -> {
            kb.setVectorStatus(status);
            if (error != null) {
                kb.setVectorError(error.length() > 500 ? error.substring(0, 500) : error);
            }
            kbRepository.updateById(kb);
        }, () -> log.warn("更新分析状态时材料不存在: kbId={}, status={}", kbId, status));
    }
}

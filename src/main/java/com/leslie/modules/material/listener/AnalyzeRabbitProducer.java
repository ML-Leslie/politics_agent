package com.leslie.modules.material.listener;

import com.leslie.common.async.AbstractRabbitMQProducer;
import com.leslie.common.constant.RabbitMQConstants;
import com.leslie.common.model.AnalyzeTaskPayload;
import com.leslie.common.model.AsyncTaskStatus;
import com.leslie.modules.material.service.repositoryService.MaterialRepositoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * 材料分析任务生产者
 * 负责发送分析任务到 RabbitMQ
 */
@Slf4j
@Component
public class AnalyzeRabbitProducer extends AbstractRabbitMQProducer<AnalyzeTaskPayload> {

    private final MaterialRepositoryService materialRepository;

    public AnalyzeRabbitProducer(RabbitTemplate rabbitTemplate, MaterialRepositoryService materialRepository) {
        super(rabbitTemplate);
        this.materialRepository = materialRepository;
    }

    /**
     * 发送分析任务到 RabbitMQ
     *
     * @param materialId 材料ID
     * @param content  材料内容
     */
    public void sendAnalyzeTask(Long materialId, String content) {
        sendTask(new AnalyzeTaskPayload(materialId, content));
    }

    @Override
    protected String taskDisplayName() {
        return "上传材料 AI 分析";
    }

    @Override
    protected String getExchange() {
        return RabbitMQConstants.NEWS_EXCHANGE;
    }

    @Override
    protected String getRoutingKey() {
        return RabbitMQConstants.NEWS_ROUTING_KEY;
    }

    @Override
    protected String payloadIdentifier(AnalyzeTaskPayload payload) {
        return "materialId=" + payload.materialId();
    }

    @Override
    protected void onSendFailed(AnalyzeTaskPayload payload, String error) {
        updateAnalyzeStatus(payload.materialId(), AsyncTaskStatus.FAILED, truncateError(error));
    }

    /**
     * 更新分析状态
     */
    private void updateAnalyzeStatus(Long materialId, AsyncTaskStatus status, String error) {
        materialRepository.findById(materialId).ifPresentOrElse(material -> {
            material.setAnalyzeStatus(status);
            if (error != null) {
                material.setAnalyzeError(error.length() > 500 ? error.substring(0, 500) : error);
            }
            materialRepository.save(material);
        }, () -> log.warn("更新分析状态时材料不存在: materialId={}, status={}", materialId, status));
    }
}
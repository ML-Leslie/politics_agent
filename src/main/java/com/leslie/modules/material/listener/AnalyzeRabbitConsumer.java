package com.leslie.modules.material.listener;

import com.leslie.common.async.AbstractRabbitMQConsumer;
import com.leslie.common.constant.RabbitMQConstants;
import com.leslie.common.model.AnalyzeTaskPayload;
import com.leslie.common.model.AsyncTaskStatus;
import com.leslie.modules.material.model.MaterialAnalysisEntity;
import com.leslie.modules.material.model.MaterialEntity;
import com.leslie.modules.material.service.MaterialGradingService;
import com.leslie.modules.material.service.repositoryService.MaterialAnalysisRepositoryService;
import com.leslie.modules.material.service.repositoryService.MaterialRepositoryService;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class AnalyzeRabbitConsumer extends AbstractRabbitMQConsumer<AnalyzeTaskPayload> {

    private final MaterialRepositoryService materialRepository;
    private final MaterialGradingService gradingService;
    private final MaterialAnalysisRepositoryService materialAnalysisRepositoryService;

    public AnalyzeRabbitConsumer(RabbitTemplate rabbitTemplate,
                                 MaterialRepositoryService materialRepository, MaterialGradingService gradingService, MaterialAnalysisRepositoryService materialAnalysisRepositoryService) {
        super(rabbitTemplate);
        this.materialRepository = materialRepository;
        this.gradingService = gradingService;
        this.materialAnalysisRepositoryService = materialAnalysisRepositoryService;
    }

    /**
     * 监听队列，Spring AMQP 自动将消息体反序列化为 {@link AnalyzeTaskPayload}。
     */
    @RabbitListener(queues = RabbitMQConstants.NEWS_ANALYZE_QUEUE, ackMode = "MANUAL")
    public void onMessage(AnalyzeTaskPayload payload, Message message, Channel channel) {
        super.handleMessage(payload, message, channel);
    }

    // ================== 模板方法实现 ==================

    @Override
    protected String taskDisplayName() {
        return "材料分析";
    }

    @Override
    protected String payloadIdentifier(AnalyzeTaskPayload payload) {
        return "materialId=" + payload.materialId();
    }

    @Override
    protected void markProcessing(AnalyzeTaskPayload payload) {
        updateAnalyzeStatus(payload.materialId(), AsyncTaskStatus.PROCESSING, null);
    }

    @Override
    protected void processBusiness(AnalyzeTaskPayload payload) {
        Long materialId = payload.materialId();
        MaterialEntity savedMaterialEntity = materialRepository.getById(materialId);
        if(savedMaterialEntity == null) {
            log.warn("材料不存在，无法分析: materialId={}",materialId);
            return;
        }

        MaterialAnalysisEntity analysis = gradingService.analyzeMaterial(payload.content());
        MaterialAnalysisEntity result = materialAnalysisRepositoryService.saveAnalysis(materialId, analysis);
        if(result == null){
            log.error("材料分析结果保存（持久化）失败");
        }
        log.info("材料分析结果保存成功");
    }

    @Override
    protected void markCompleted(AnalyzeTaskPayload payload) {
        updateAnalyzeStatus(payload.materialId(), AsyncTaskStatus.COMPLETED, null);
    }

    @Override
    protected void markFailed(AnalyzeTaskPayload payload, String error) {
        updateAnalyzeStatus(payload.materialId(), AsyncTaskStatus.FAILED, error);
    }

    @Override
    protected void retryMessage(AnalyzeTaskPayload payload, int retryCount) {
        rabbitTemplate.convertAndSend(
                RabbitMQConstants.NEWS_EXCHANGE,
                RabbitMQConstants.NEWS_ROUTING_KEY,
                payload,
                msg -> {
                    msg.getMessageProperties().setHeader("x-retry-count", retryCount);
                    return msg;
                });
        log.info("任务已触发重试, materialId={}, retryCount={}", payload.materialId(), retryCount);
    }

    // ================== 内部方法 ==================

    private void updateAnalyzeStatus(Long materialId, AsyncTaskStatus status, String error) {
        try {
            materialRepository.findById(materialId).ifPresentOrElse(material -> {
                material.setAnalyzeStatus(status);
                material.setAnalyzeError(error);
                materialRepository.updateById(material);
                log.debug("分析状态已更新: materialId={}, status={}", materialId, status);
            }, () -> log.warn("更新分析状态时材料不存在: materialId={}, status={}", materialId, status));
        } catch (Exception e) {
            log.error("更新分析状态失败: materialId={}, status={}, error={}", materialId, status, e.getMessage(), e);
        }
    }
}
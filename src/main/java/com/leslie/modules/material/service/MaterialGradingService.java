package com.leslie.modules.material.service;

import cn.hutool.json.JSONUtil;
import com.leslie.common.ai.StructuredOutputInvoker;
import com.leslie.common.exception.BusinessException;
import com.leslie.common.exception.ErrorCode;
import com.leslie.modules.material.model.MaterialAnalysisEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class MaterialGradingService {

    private static final Logger log = LoggerFactory.getLogger(MaterialGradingService.class);

    private final ChatClient chatClient;
    private final PromptTemplate systemPromptTemplate;
    private final PromptTemplate userPromptTemplate;
    private final BeanOutputConverter<MaterialAnalysisResponseDTO> outputConverter;
    private final StructuredOutputInvoker structuredOutputInvoker;

    private record MaterialAnalysisResponseDTO(
        String aiSummary,
        String aiTrendAnalysis,
        List<String> aiHighlightsJson,
        List<String> aiKnowledgePointsJson
    ) {}

    public MaterialGradingService(
            ChatClient.Builder chatClientBuilder,
            @Value("classpath:prompts/material-analysis-system.st") Resource systemPromptResource,
            @Value("classpath:prompts/material-analysis-user.st") Resource userPromptResource,
            StructuredOutputInvoker structuredOutputInvoker) throws IOException {
        this.chatClient = chatClientBuilder.build();
        this.systemPromptTemplate = new PromptTemplate(systemPromptResource.getContentAsString(StandardCharsets.UTF_8));
        this.userPromptTemplate = new PromptTemplate(userPromptResource.getContentAsString(StandardCharsets.UTF_8));
        this.outputConverter = new BeanOutputConverter<>(MaterialAnalysisResponseDTO.class);
        this.structuredOutputInvoker = structuredOutputInvoker;
    }

    /**
     * 材料输入 AI 分析
     * @param materialContent 材料的内容
     * @return {@link MaterialAnalysisEntity} 包含 AI 分析结果的实体对象
     */
    public MaterialAnalysisEntity analyzeMaterial(String materialContent) {
        log.info("开始分析材料，文本长度为：{}" , materialContent.length());

        try{
            // 加载系统提示词
            String systemPrompt = systemPromptTemplate.render();

            // 加载用户提示词并填充变量
            Map<String, Object> variables = new HashMap<>();
            variables.put("materialContent", materialContent);
            String userPrompt = userPromptTemplate.render(variables);

            // 添加格式指令到系统提示词
            String systemPromptWithFormat = systemPrompt + "\n\n" + outputConverter.getFormat();

            MaterialAnalysisResponseDTO dto;

            // 调用 AI
            try {
                dto = structuredOutputInvoker.invoke(
                        chatClient,
                        systemPromptWithFormat,
                        userPrompt,
                        outputConverter,
                        ErrorCode.MATERIAL_ANALYSIS_FAILED,
                        "材料分析失败：",
                        "材料分析",
                        log
                );
                log.debug("AI响应解析成功");
            } catch (Exception e) {
                log.error("材料分析AI调用失败: {}", e.getMessage(), e);
                throw new BusinessException(ErrorCode.MATERIAL_ANALYSIS_FAILED, "材料分析失败：" + e.getMessage());
            }

            // 转换为业务对象
            MaterialAnalysisEntity result = convertToResponse(dto, materialContent);
            log.info("材料分析完成");

            return result;
        } catch (Exception e) {
            log.error("材料分析失败: {}", e.getMessage(), e);
            return createErrorResponse(materialContent, e.getMessage());
        }
    }

    private MaterialAnalysisEntity createErrorResponse(String materialContent, String errorMessage) {
        MaterialAnalysisEntity entity = new MaterialAnalysisEntity();
        entity.setContent(materialContent);
        entity.setAiSummary("分析失败: " + errorMessage);
        return entity;
    }

    private MaterialAnalysisEntity convertToResponse(MaterialAnalysisResponseDTO dto, String materialContent) {
        MaterialAnalysisEntity entity = new MaterialAnalysisEntity();
        entity.setContent(materialContent);
        entity.setAiSummary(dto.aiSummary());
        entity.setAiTrendAnalysis(dto.aiTrendAnalysis());

        // 将 List<String> 转换为 JSON 字符串存储
        entity.setAiHighlightsJson(JSONUtil.toJsonStr(dto.aiHighlightsJson()));
        entity.setAiKnowledgePointsJson(JSONUtil.toJsonStr(dto.aiKnowledgePointsJson()));

        return entity;
    }
}

package com.leslie.modules.chat.tools;

import com.leslie.common.exception.BusinessException;
import com.leslie.common.exception.ErrorCode;
import com.leslie.modules.knowledgebase.model.KnowledgeBaseEntity;
import com.leslie.modules.knowledgebase.service.KnowledgeBaseVectorService;
import com.leslie.modules.knowledgebase.service.repositoryService.KnowledgeBaseRepositoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 知识库检索工具（暴露给 LLM 的 function calling）
 * <p>
 * LLM 在需要引用知识库内容时自主调用此工具进行混合检索（向量 + 关键词）。
 */
@Component
@Slf4j
public class HybridSearchTool {

    private final KnowledgeBaseVectorService vectorService;
    private final KnowledgeBaseRepositoryService kbRepository;

    public HybridSearchTool(KnowledgeBaseVectorService vectorService,
                            KnowledgeBaseRepositoryService kbRepository) {
        this.vectorService = vectorService;
        this.kbRepository = kbRepository;
    }

    /**
     * 在知识库中执行混合检索（向量语义 + 关键词精确匹配）
     *
     * @param query    搜索查询文本
     * @param kbNames  知识库名称列表，不指定则搜索全部
     * @param topK     返回结果数，默认 8
     * @param minScore 最小相似度阈值（0-1），默认 0.28
     * @return 格式化后的检索结果文本
     */
    @Tool(name = "searchKnowledgeBase",
            description = """
                    在知识库中检索与查询相关的文档片段。
                    当用户问题需要引用知识库中的具体内容时调用此工具。
                    如果用户提到了具体的知识库名称，通过 kbNames 参数指定。""")
    public String searchKnowledgeBase(
            @ToolParam(description = "搜索查询文本，提取用户问题中的核心关键词") String query,
            @ToolParam(description = "知识库名称列表。如果用户问题中提到了具体的知识库名称，在此指定；如果未提及，留空则搜索全部知识库") List<String> kbNames,
            @ToolParam(required = false, description = "返回结果数，默认8") Double topK,
            @ToolParam(required = false, description = "最小相似度阈值0-1，默认0.28") Double minScore
    ) {
        int resolvedTopK = (topK != null) ? topK.intValue() : 8;
        double resolvedMinScore = (minScore != null) ? minScore : 0.28;

        List<Long> fileIds = resolveNamesToFileIds(kbNames);

        List<Document> docs = vectorService.hybridSearch(query, fileIds, resolvedTopK, resolvedMinScore);
        log.info("工具调用 searchKnowledgeBase: query={}, kbNames={}, topK={}, minScore={}, 命中={}",
                query, kbNames, resolvedTopK, resolvedMinScore, docs.size());

        if (docs.isEmpty()) {
            return "未检索到相关文档";
        }
        return docs.stream()
                .map(doc -> doc.getText() + "\n[来源: " + doc.getMetadata().getOrDefault("kb_id", "未知") + "]")
                .collect(Collectors.joining("\n\n---\n\n"));
    }

    /**
     * 将知识库名称列表解析为文件 ID 列表
     */
    private List<Long> resolveNamesToFileIds(List<String> names) {
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        List<String> uniqueNames = names.stream().distinct().toList();
        List<Long> allFileIds = new ArrayList<>();
        for (String name : uniqueNames) {
            List<KnowledgeBaseEntity> files = kbRepository.findByName(name);
            if (files.isEmpty()) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "知识库不存在: " + name);
            }
            files.stream()
                    .map(KnowledgeBaseEntity::getId)
                    .forEach(allFileIds::add);
        }
        log.info("工具 name→fileId 解析: names={}, fileIds={}", uniqueNames, allFileIds);
        return allFileIds;
    }
}

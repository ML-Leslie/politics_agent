package com.leslie.modules.knowledgebase.service;

import com.hankcs.hanlp.HanLP;
import com.leslie.modules.knowledgebase.service.repositoryService.Impl.VectorRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 知识库向量存储
 * 文档分块、向量化和检索
 */
@Slf4j
@Service
public class KnowledgeBaseVectorService {
    /**
     * 阿里云 DashScope Embedding API 批量大小限制
     */
    private static final int MAX_BATCH_SIZE = 10;

    /** 查询侧关键词提取数量（查询比 chunk 短，取较少关键词避免噪音） */
    private static final int QUERY_KEYWORD_TOP_N = 3;

    /** 关键词召回数量系数：关键词结果数为向量 topK 的一半 */
    private static final double KEYWORD_TOPK_RATIO = 0.5;

    /** 关键词召回最小数量 */
    private static final int MIN_KEYWORD_TOPK = 3;

    private final VectorRepository vectorRepository;
    private final VectorStore vectorStore;
    private final ContentSplitterService contentSplitterService;
    private final KeywordsExtractionService keywordsExtractionService;

    public KnowledgeBaseVectorService(VectorRepository vectorRepository,
                                       VectorStore vectorStore,
                                       ContentSplitterService contentSplitterService,
                                       KeywordsExtractionService keywordsExtractionService) {
        this.vectorRepository = vectorRepository;
        this.vectorStore = vectorStore;
        this.contentSplitterService = contentSplitterService;
        this.keywordsExtractionService = keywordsExtractionService;
    }

    /**
     * 将知识库内容向量化
     * @param knowledgeBaseId 知识库 ID
     * @param content 知识库文本内容
     */
    @Transactional
    public void vectorizeAndStore(Long knowledgeBaseId, String content) {
        log.info("开始向量化知识库: kbId={}, contentLength={}", knowledgeBaseId, content.length());
        try{
            // 删除旧向量数据
            deleteByKnowledgeBaseId(knowledgeBaseId);

            // 构建基础元数据（TODO：后续可由 MetadataExtractorService 扩展）
            Map<String, Object> metadata = Map.of(
                    "kb_id", knowledgeBaseId.toString()
            );

            // 将文本分块
            List<Document> chunks = contentSplitterService.apply(
                List.of(new Document(content))
            );

            log.info("文本分块完成");

            // 为每个块添加 metadata
            // 统一使用 String 类型存储，确保查询一致性
            chunks.forEach(chunk -> chunk.getMetadata().putAll(metadata));

            // 分批向量化并存储
            int totalChunks = chunks.size();
            int batchCount = (totalChunks + MAX_BATCH_SIZE - 1) / MAX_BATCH_SIZE; // 向上取整
            log.info("开始分批向量化: 总共 {} 个chunks，分 {} 批处理，每批最多 {} 个",
                    totalChunks, batchCount, MAX_BATCH_SIZE);
            for (int i = 0; i < batchCount; i++) {
                int start = i * MAX_BATCH_SIZE;
                int end = Math.min(start + MAX_BATCH_SIZE, totalChunks);
                List<Document> batch = chunks.subList(start, end);
                log.debug("处理第 {}/{} 批: chunks {}-{}", i + 1, batchCount, start + 1, end);
                vectorStore.add(batch);
            }

            log.info("知识库向量化完成: kbId={}, chunks={}, batches={}",
                    knowledgeBaseId, totalChunks, batchCount);
        } catch (Exception e) {
            log.error("向量化知识库失败: kbId={}, error={}", knowledgeBaseId, e.getMessage(), e);
            throw new RuntimeException("向量化知识库失败: " + e.getMessage(), e);
        }
    }

    /**
     * 删除指定知识库的所有向量数据
     * 委托给 VectorRepository 处理
     *
     * @param knowledgeBaseId 知识库ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteByKnowledgeBaseId(Long knowledgeBaseId) {
        try {
            vectorRepository.deleteByKnowledgeBaseId(knowledgeBaseId);
        } catch (Exception e) {
            log.error("删除向量数据失败: kbId={}, error={}", knowledgeBaseId, e.getMessage(), e);
            // 不抛出异常，允许继续执行其他删除操作
            // 如果确实需要严格保证，可以取消下面的注释
            // throw new RuntimeException("删除向量数据失败: " + e.getMessage(), e);
        }
    }

    public List<Document> similaritySearch(String query, List<Long> knowledgeBaseIds, int topK, double minScore) {
        log.info("向量相似度搜索: query={}, kbIds={}, topK={}, minScore={}",
                query, knowledgeBaseIds, topK, minScore);

        try {
            SearchRequest.Builder builder = SearchRequest.builder()
                    .query(query)
                    .topK(Math.max(topK, 1));

            if (minScore > 0) {
                builder.similarityThreshold(minScore);
            }

            if (knowledgeBaseIds != null && !knowledgeBaseIds.isEmpty()) {
                builder.filterExpression(buildKbFilterExpression(knowledgeBaseIds));
            }

            List<Document> results = vectorStore.similaritySearch(builder.build());
            if (results == null) {
                return List.of();
            }

            log.info("搜索完成: 找到 {} 个相关文档", results.size());
            return results;

        } catch (Exception e) {
            log.warn("向量搜索前置过滤失败，回退到本地过滤: {}", e.getMessage());
            return similaritySearchFallback(query, knowledgeBaseIds, topK, minScore);
        }
    }

    private List<Document> similaritySearchFallback(String query, List<Long> knowledgeBaseIds, int topK, double minScore) {
        try {
            // 回退检索仍保留 topK/minScore，避免兜底路径引入过多弱相关命中
            SearchRequest.Builder builder = SearchRequest.builder()
                    .query(query)
                    .topK(Math.max(topK * 3, topK));
            if (minScore > 0) {
                builder.similarityThreshold(minScore);
            }

            List<Document> allResults = vectorStore.similaritySearch(builder.build());
            if (allResults == null || allResults.isEmpty()) {
                return List.of();
            }

            if (knowledgeBaseIds != null && !knowledgeBaseIds.isEmpty()) {
                allResults = allResults.stream()
                        .filter(doc -> isDocInKnowledgeBases(doc, knowledgeBaseIds))
                        .collect(Collectors.toList());
            }

            List<Document> results = allResults.stream()
                    .limit(topK)
                    .collect(Collectors.toList());

            log.info("回退检索完成: 找到 {} 个相关文档", results.size());
            return results;
        } catch (Exception e) {
            log.error("向量搜索失败: {}", e.getMessage(), e);
            throw new RuntimeException("向量搜索失败: " + e.getMessage(), e);
        }
    }

    /**
     * 混合检索：向量语义搜索 + 关键词精确匹配（两路召回）
     * <p>
     * 1. 先执行向量语义搜索
     * 2. 从查询中提取关键词，执行关键词精确匹配搜索
     * 3. 合并结果：向量结果在前，关键词结果在后，按 ID 去重
     *
     * @param query            用户查询文本
     * @param knowledgeBaseIds 知识库 ID 列表
     * @param topK             向量搜索返回的最大结果数
     * @param minScore         向量搜索最小相似度阈值
     * @return 合并后的 Document 列表（去重后）
     */
    public List<Document> hybridSearch(String query, List<Long> knowledgeBaseIds,
                                        int topK, double minScore) {
        // 第一路：向量语义召回
        List<Document> vectorResults = similaritySearch(query, knowledgeBaseIds, topK, minScore);

        // 提取查询关键词
        String queryKeywords = extractQueryKeywords(query);
        if (queryKeywords == null || queryKeywords.isBlank()) {
            log.debug("查询未提取到有效关键词，跳过关键词召回");
            return vectorResults;
        }

        // 第二路：关键词精确匹配召回
        int keywordTopK = Math.max((int) Math.ceil(topK * KEYWORD_TOPK_RATIO), MIN_KEYWORD_TOPK);
        List<Document> keywordResults = vectorRepository.keywordSearch(
                queryKeywords, knowledgeBaseIds, keywordTopK);

        if (keywordResults.isEmpty()) {
            log.debug("关键词搜索无结果");
            return vectorResults;
        }

        // 合并去重：向量在前，关键词补充在后
        List<Document> merged = mergeAndDeduplicate(vectorResults, keywordResults);

        log.info("混合检索完成: 向量结果={}, 关键词结果={}, 合并后={}",
                vectorResults.size(), keywordResults.size(), merged.size());

        return merged;
    }

    /**
     * 从用户查询中提取关键词
     * <p>
     * 使用 HanLP TextRank（与 chunk 侧相同算法），但 topN 更小，
     * 因为查询通常比 chunk 短很多。
     *
     * @return 逗号分隔的关键词字符串；查询过短或提取失败时返回 null
     */
    private String extractQueryKeywords(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        // 查询过短时跳过（与 KeywordsExtractionService 保持一致）
        if (query.trim().length() < 20) {
            log.debug("查询文本过短（{} 字符），跳过关键词提取", query.trim().length());
            return null;
        }

        try {
            List<String> keywords = HanLP.extractKeyword(query.trim(), QUERY_KEYWORD_TOP_N);
            if (keywords == null || keywords.isEmpty()) {
                return null;
            }
            String result = String.join(",", keywords);
            log.debug("查询关键词提取: query='{}', keywords='{}'", query, result);
            return result;
        } catch (Exception e) {
            log.warn("查询关键词提取失败: query='{}', error={}", query, e.getMessage());
            return null;
        }
    }

    /**
     * 合并向量结果和关键词结果：向量在前，关键词补充，按 ID 去重。
     * <p>
     * 去重策略：以 Document.id（UUID）为唯一键。
     * 向量结果中的 ID 优先保留（保留其原始向量分数），
     * 关键词结果中与向量结果重复的条目被丢弃。
     */
    private List<Document> mergeAndDeduplicate(List<Document> vectorResults,
                                                List<Document> keywordResults) {
        if (vectorResults == null || vectorResults.isEmpty()) {
            return keywordResults != null ? new ArrayList<>(keywordResults) : List.of();
        }
        if (keywordResults == null || keywordResults.isEmpty()) {
            return new ArrayList<>(vectorResults);
        }

        // 收集向量结果中已有的 ID
        Set<String> seenIds = vectorResults.stream()
                .map(Document::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));

        List<Document> merged = new ArrayList<>(vectorResults);

        // 追加关键词结果中未重复的条目
        for (Document kwDoc : keywordResults) {
            String id = kwDoc.getId();
            if (id != null && !seenIds.contains(id)) {
                merged.add(kwDoc);
                seenIds.add(id);
            }
        }

        return merged;
    }

    private String buildKbFilterExpression(List<Long> knowledgeBaseIds) {
        String values = knowledgeBaseIds.stream()
                .filter(Objects::nonNull)
                .map(String::valueOf)
                .map(id -> "'" + id + "'")
                .collect(Collectors.joining(", "));
        return "kb_id in [" + values + "]";
    }

    private boolean isDocInKnowledgeBases(Document doc, List<Long> knowledgeBaseIds) {
        Object kbId = doc.getMetadata().get("kb_id");
        if (kbId == null) {
            return false;
        }
        try {
            Long kbIdLong = kbId instanceof Long
                    ? (Long) kbId
                    : Long.parseLong(kbId.toString());
            return knowledgeBaseIds.contains(kbIdLong);
        } catch (NumberFormatException e) {
            return false;
        }
    }
}

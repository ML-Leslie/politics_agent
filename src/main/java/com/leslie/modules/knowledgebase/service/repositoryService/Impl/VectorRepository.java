package com.leslie.modules.knowledgebase.service.repositoryService.Impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 向量存储 Repository
 * 负责向量数据增删改查
 * <p>
 * 注意：向量表 vector_store 由 Spring AI PgVectorStore 自动管理，
 * 没有对应的 MyBatis-Plus 实体，因此直接使用 JdbcTemplate 执行原生 SQL。
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class VectorRepository {

    private final JdbcTemplate jdbcTemplate;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 删除指定知识库的所有向量数据
     * <p>
     * Spring AI PgVectorStore 默认表名为 vector_store，元数据存储在 metadata 字段（JSONB 类型）。
     * 使用 metadata->>'kb_id' 提取 JSON 字段值进行匹配，兼容 json 和 jsonb 类型。
     * 避开了 PostgreSQL 的 '?' 操作符，不会与 JDBC 占位符冲突。
     *
     * @param knowledgeBaseId 知识库ID
     * @return 删除的行数
     */
    @Transactional(rollbackFor = Exception.class)
    public int deleteByKnowledgeBaseId(Long knowledgeBaseId) {
        log.info("开始删除知识库向量数据: kbId={}", knowledgeBaseId);

        /*
         * 同时匹配 kb_id（字符串）和 kb_id_long（数值）两种情况，
         * 覆盖不同场景下存入 metadata 的类型差异。
         * metadata->>'key' 返回 text 类型，在 json/jsonb 下均可用。
         */
        String sql = """
                DELETE FROM vector_store
                WHERE metadata->>'kb_id' = ?
                   OR (metadata->>'kb_id_long' IS NOT NULL AND (metadata->>'kb_id_long')::bigint = ?)
                """;

        try {
            int deletedRows = jdbcTemplate.update(sql, knowledgeBaseId.toString(), knowledgeBaseId);

            if (deletedRows > 0) {
                log.info("成功删除知识库向量数据: kbId={}, 删除行数={}", knowledgeBaseId, deletedRows);
            } else {
                log.info("未找到相关向量数据，无需删除: kbId={}", knowledgeBaseId);
            }

            return deletedRows;

        } catch (Exception e) {
            log.error("删除向量数据失败: kbId={}, error={}", knowledgeBaseId, e.getMessage(), e);
            throw new RuntimeException("删除向量数据失败: " + e.getMessage(), e);
        }
    }

    /**
     * 关键词精确匹配搜索
     * <p>
     * 将 metadata->>'keywords'（逗号分隔的关键词字符串）转为 PostgreSQL 数组，
     * 使用 {@code &&} 数组重叠操作符匹配查询关键词，按匹配数量降序排列。
     * <p>
     * 仅当 chunk 的 metadata 中包含 keywords 字段时才可能被命中；
     * 使用 {@code string_to_array + &&} 而非 {@code LIKE}，避免子串误匹配。
     *
     * @param commaSeparatedKeywords 从用户查询中提取的关键词，逗号分隔，如 "改革开放,经济政策"
     * @param knowledgeBaseIds       知识库 ID 列表（null 或空表示不限制）
     * @param topK                   返回的最大结果数
     * @return 匹配的 Document 列表，按 match_count 降序排列
     */
    public List<Document> keywordSearch(String commaSeparatedKeywords,
                                         List<Long> knowledgeBaseIds,
                                         int topK) {
        if (commaSeparatedKeywords == null || commaSeparatedKeywords.isBlank()) {
            return List.of();
        }
        if (topK <= 0) {
            return List.of();
        }

        log.info("关键词搜索: keywords={}, kbIds={}, topK={}",
                commaSeparatedKeywords, knowledgeBaseIds, topK);

        StringBuilder sql = new StringBuilder();
        sql.append("""
                SELECT id, content, metadata,
                       (SELECT count(*)
                        FROM unnest(string_to_array(metadata->>'keywords', ',')) AS kw
                        WHERE kw = ANY(string_to_array(?, ','))) AS match_count
                FROM vector_store
                WHERE metadata->>'keywords' IS NOT NULL
                  AND string_to_array(metadata->>'keywords', ',') && string_to_array(?, ',')
                """);

        List<Object> params = new ArrayList<>();
        params.add(commaSeparatedKeywords); // 子查询 ANY 匹配
        params.add(commaSeparatedKeywords); // && 重叠过滤

        if (knowledgeBaseIds != null && !knowledgeBaseIds.isEmpty()) {
            sql.append(" AND metadata->>'kb_id' IN (");
            sql.append(knowledgeBaseIds.stream()
                    .map(id -> "?")
                    .collect(Collectors.joining(", ")));
            sql.append(")");
            knowledgeBaseIds.forEach(id -> params.add(id.toString()));
        }

        sql.append(" ORDER BY match_count DESC LIMIT ?");
        params.add(topK);

        try {
            List<Document> results = jdbcTemplate.query(
                    sql.toString(),
                    new KeywordSearchRowMapper(),
                    params.toArray()
            );
            log.info("关键词搜索完成: 找到 {} 个匹配块", results.size());
            return results;
        } catch (Exception e) {
            log.error("关键词搜索失败（优雅降级，返回空列表）: {}", e.getMessage(), e);
            return List.of();
        }
    }

    /**
     * 关键词搜索结果行映射器
     * <p>
     * 从 vector_store 表查询结果构造 Spring AI Document，
     * 并标记 search_source="keyword" 和 keyword_match_count 供下游识别。
     */
    private static class KeywordSearchRowMapper implements RowMapper<Document> {
        @Override
        public Document mapRow(ResultSet rs, int rowNum) throws SQLException {
            String id = rs.getString("id");
            String content = rs.getString("content");
            String metadataJson = rs.getString("metadata");
            int matchCount = rs.getInt("match_count");

            Map<String, Object> metadata;
            try {
                metadata = OBJECT_MAPPER.readValue(metadataJson,
                        new TypeReference<Map<String, Object>>() {});
            } catch (Exception e) {
                metadata = new java.util.HashMap<>();
                log.warn("解析 metadata JSON 失败: id={}, error={}", id, e.getMessage());
            }
            metadata.put("keyword_match_count", matchCount);
            metadata.put("search_source", "keyword");
            // 关键词搜索结果没有余弦距离，使用 1.0 作为哨兵值（最大距离 = 最不相似）
            metadata.put("distance", 1.0);

            return new Document(id, content, metadata);
        }
    }
}

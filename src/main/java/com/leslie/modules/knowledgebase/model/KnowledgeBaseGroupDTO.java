package com.leslie.modules.knowledgebase.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识库分组视图（按 name 聚合多个文件）
 */
public record KnowledgeBaseGroupDTO(
        String name,
        int fileCount,
        List<FileInfo> files
) {
    public record FileInfo(
            Long id,
            String originalFilename,
            Long fileSize,
            String vectorStatus,
            Integer chunkCount,
            LocalDateTime uploadedAt
    ) {}
}
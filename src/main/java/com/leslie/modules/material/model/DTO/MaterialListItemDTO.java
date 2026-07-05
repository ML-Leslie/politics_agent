package com.leslie.modules.material.model.DTO;

import com.leslie.common.model.AsyncTaskStatus;

import java.time.LocalDateTime;

/**
 * 材料列表 DTO
 */
public record MaterialListItemDTO (
    Long id,
    String filename,
    Long fileSize,
    LocalDateTime uploadedAt,
    Integer accessCount,
    LocalDateTime lastAnalyzedAt,
    AsyncTaskStatus analyzeStatus
) {}

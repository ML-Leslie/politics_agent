package com.leslie.modules.material.model.DTO;

import com.baomidou.mybatisplus.annotation.TableField;
import com.leslie.common.config.JsonbTypeHandler;

public class MaterialAnalysisEntityDTO {
    // ============= AI 分析结果 =============
    private String aiSummary;      // AI 总体总结
    private String aiTrendAnalysis;// 政治风向/深层逻辑解析

    // 核心金句划线与解析 (JSON数组格式)
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String aiHighlightsJson;

    // 提炼的相关知识点 (JSON数组格式)
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String aiKnowledgePointsJson;
}

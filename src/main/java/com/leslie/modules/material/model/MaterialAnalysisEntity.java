package com.leslie.modules.material.model;

import com.baomidou.mybatisplus.annotation.*;
import com.leslie.common.config.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

@Getter
@Setter
@TableName(value = "material_analyses", autoResultMap = true)
public class MaterialAnalysisEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    // 关联底层的物理文件
    // 文本粘贴与网页文件 fileId 为 null
    private Long fileId;

    // 来源类型：0-文本粘贴, 1-网页抓取, 2-文件上传
    private Integer sourceType;

    private String content;        // 材料纯文本内容 (从 MaterialEntity 的 extractedText 同步过来，或者是爬虫抓取的内容)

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

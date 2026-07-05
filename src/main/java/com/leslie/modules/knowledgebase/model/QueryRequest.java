package com.leslie.modules.knowledgebase.model;

import java.util.List;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

/**
 * 知识库查询请求
 */
public record QueryRequest(
        @NotEmpty(message = "至少选择一个知识库")
        List<String> names,  // 知识库名称列表

        @NotBlank(message = "问题不能为空")
        String question
) {}
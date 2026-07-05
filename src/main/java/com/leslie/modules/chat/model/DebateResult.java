package com.leslie.modules.chat.model;

import java.util.List;

/**
 * 多角度辩论的结构化返回结果
 *
 * @param perspectives      各视角分析列表
 * @param synthesis         综合摘要（Synthesizer 汇总产出）
 * @param consensusPoints   各视角的共识点
 * @param divergencePoints  各视角的分歧点
 * @param roundsUsed        实际辩论轮数
 */
public record DebateResult(
        List<PerspectiveAnalysis> perspectives,
        String synthesis,
        List<String> consensusPoints,
        List<String> divergencePoints,
        int roundsUsed
) {

    /**
     * 单个视角的深度分析
     */
    public record PerspectiveAnalysis(
            String dimension,        // 视角名称，如"经济影响"
            String analysis,         // 该视角的深度分析文本
            String confidenceLevel   // HIGH / MEDIUM / LOW
    ) {}

    /**
     * 转为 Orchestrator 可读的格式化文本
     */
    public String toContextText() {
        if (perspectives == null || perspectives.isEmpty()) {
            return "【多角度辩论】未生成有效分析。";
        }

        StringBuilder sb = new StringBuilder("【多角度辩论分析】\n");
        sb.append("共 ").append(perspectives.size()).append(" 个视角，")
                .append(roundsUsed).append(" 轮辩论\n\n");

        // 各视角分析
        for (int i = 0; i < perspectives.size(); i++) {
            var p = perspectives.get(i);
            sb.append("## ").append(i + 1).append(". ").append(p.dimension())
                    .append("（置信度：").append(p.confidenceLevel()).append("）\n");
            sb.append(p.analysis()).append("\n\n");
        }

        // 综合摘要
        if (synthesis != null && !synthesis.isBlank()) {
            sb.append("## 综合摘要\n").append(synthesis).append("\n\n");
        }

        // 共识点
        if (consensusPoints != null && !consensusPoints.isEmpty()) {
            sb.append("## 各视角共识\n");
            for (String point : consensusPoints) {
                sb.append("- ").append(point).append("\n");
            }
            sb.append("\n");
        }

        // 分歧点
        if (divergencePoints != null && !divergencePoints.isEmpty()) {
            sb.append("## 各视角分歧\n");
            for (String point : divergencePoints) {
                sb.append("- ").append(point).append("\n");
            }
            sb.append("\n");
        }

        return sb.toString();
    }
}

package com.leslie.modules.chat.model;

import java.util.List;

/**
 * 关联发现 Agent 的结构化返回结果
 *
 * @param sources     经过 Critic 筛选的高质量来源
 * @param quality     整体质量总结
 * @param gapAnalysis KB 缺口分析
 * @param roundsUsed  实际使用的搜索轮数
 */
public record DiscoveryResult(
        List<CuratedSource> sources,
        QualitySummary quality,
        GapAnalysis gapAnalysis,
        int roundsUsed
) {

    /**
     * 经过筛选的单条来源
     */
    public record CuratedSource(
            String title,
            String url,
            String snippet,
            String authority,    // OFFICIAL / ACADEMIC / NEWS / BLOG / UNKNOWN
            String relevance,    // HIGH / MEDIUM / LOW
            boolean isComplementary,
            String qualityNote
    ) {}

    /**
     * 整体质量总结
     */
    public record QualitySummary(
            int totalFound,
            int kept,
            int discarded,
            String overallAssessment
    ) {}

    /**
     * 知识库缺口分析
     */
    public record GapAnalysis(
            List<String> coveredByKB,
            List<String> gapsFound,
            List<String> gapsFilled
    ) {}

    /**
     * 转为给 Orchestrator 看的可读文本
     */
    public String toContextText() {
        if (sources == null || sources.isEmpty()) {
            return "【联网搜索】未找到高质量增量信息。" +
                    (quality != null ? " " + quality.overallAssessment() : "");
        }
        StringBuilder sb = new StringBuilder("【联网搜索增量信息】\n");
        if (quality != null) {
            sb.append("质量概要: 找到").append(quality.totalFound())
                    .append("条，保留").append(quality.kept())
                    .append("条，丢弃").append(quality.discarded()).append("条\n");
        }
        if (gapAnalysis != null && gapAnalysis.gapsFilled() != null && !gapAnalysis.gapsFilled().isEmpty()) {
            sb.append("填补的信息缺口: ").append(String.join("、", gapAnalysis.gapsFilled())).append("\n");
        }
        sb.append("\n--- 高质量来源 ---\n");
        for (int i = 0; i < sources.size(); i++) {
            var s = sources.get(i);
            sb.append(i + 1).append(". ").append(s.title()).append("\n");
            sb.append("   来源: ").append(s.url()).append("\n");
            sb.append("   权威性: ").append(s.authority()).append(" | 相关性: ").append(s.relevance()).append("\n");
            if (s.isComplementary()) sb.append("   [补充KB缺口]\n");
            sb.append("   摘要: ").append(s.snippet()).append("\n");
            if (s.qualityNote() != null && !s.qualityNote().isBlank()) {
                sb.append("   评语: ").append(s.qualityNote()).append("\n");
            }
        }
        return sb.toString();
    }
}

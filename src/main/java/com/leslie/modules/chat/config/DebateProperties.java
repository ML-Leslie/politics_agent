package com.leslie.modules.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 多角度辩论 Agent 配置
 * <p>
 * 控制 PerspectiveThinker 的并行数、模型选择、交叉审阅开关等。
 */
@ConfigurationProperties(prefix = "app.debate")
public record DebateProperties(
        /** Thinker 模型（需要深度推理能力），默认 qwen-plus */
        String thinkerModel,
        /** Synthesizer 模型（汇总分析，快速廉价即可），默认 deepseek-v4-flash */
        String synthesizerModel,
        /** 最大并行 Thinker 数，防止 API 并发超限 */
        int maxParallelThinkers,
        /** 是否启用交叉审阅（Phase 2），默认关闭 */
        boolean enableCrossReview,
        /** Thinker 推理温度（需要发散思维），默认 0.6 */
        double thinkerTemperature
) {
    public DebateProperties {
        if (thinkerModel == null || thinkerModel.isBlank()) thinkerModel = "qwen-plus";
        if (synthesizerModel == null || synthesizerModel.isBlank()) synthesizerModel = "deepseek-v4-flash";
        if (maxParallelThinkers <= 0) maxParallelThinkers = 6;
        if (thinkerTemperature <= 0 || thinkerTemperature > 2) thinkerTemperature = 0.6;
    }
}

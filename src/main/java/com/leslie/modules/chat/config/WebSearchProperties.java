package com.leslie.modules.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 联网搜索 + 关联发现 Agent 模型配置
 */
@ConfigurationProperties(prefix = "app.discovery")
public record WebSearchProperties(
        /** 搜索后端：DUCKDUCKGO / SEARXNG */
        String backend,
        /** SearXNG 自部署地址 */
        String searxngBaseUrl,
        /** Brave Search API Key */
        String braveApiKey,
        /** 最大搜索轮数，防止无限循环 */
        int maxRounds,
        /** 每轮返回结果数 */
        int resultsPerRound,
        /** Searcher 模型（规划搜索策略，需要推理能力） */
        String searcherModel,
        /** Critic 模型（评判搜索结果质量，快速廉价即可） */
        String criticModel
) {
    public WebSearchProperties {
        if (backend == null || backend.isBlank()) backend = "DUCKDUCKGO";
        if (maxRounds <= 0) maxRounds = 3;
        if (resultsPerRound <= 0) resultsPerRound = 5;
        if (searcherModel == null || searcherModel.isBlank()) searcherModel = "qwen-plus";
        if (criticModel == null || criticModel.isBlank()) criticModel = "qwen-turbo";
    }
}

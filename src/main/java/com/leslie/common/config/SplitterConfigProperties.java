package com.leslie.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 语义分块配置属性
 * <p>
 * 控制 ContentSplitterService 的句子级语义切割行为：
 * 使用本地轻量级 ONNX 嵌入模型（bge-small-zh-v1.5）计算句子向量，
 * 通过相邻句子余弦相似度找到语义转折点进行切割。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.splitter")
public class SplitterConfigProperties {

    /** ONNX 模型文件路径（bge-small-zh-v1.5） */
    private String modelPath = "/data/models/bge-small-zh-v1.5/model.onnx";

    /** HuggingFace Tokenizer 配置文件路径 */
    private String tokenizerPath = "/data/models/bge-small-zh-v1.5/tokenizer.json";

    /** 语义转折点判定阈值（0-1），相邻句子相似度低于此值判定为切割点 */
    private double similarityThreshold = 0.6;

    /** 每个 chunk 最少包含的句子数，防止过度切割 */
    private int minChunkSentences = 3;

    /** 每个 chunk 最多包含的句子数，硬上限 */
    private int maxChunkSentences = 15;

    /** 每个 chunk 最大字符数，安全上限（text-embedding-v3 token 上限约 8192） */
    private int maxChunkChars = 2000;

    /** 是否启用关键词提取（HanLP TextRank） */
    private boolean enableKeywordExtraction = true;

    /** 每个 chunk 提取的关键词数量 */
    private int keywordTopN = 5;
}

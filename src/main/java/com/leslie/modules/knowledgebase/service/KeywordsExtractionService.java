package com.leslie.modules.knowledgebase.service;

import com.hankcs.hanlp.HanLP;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 中文关键词提取服务
 * <p>
 * 使用 HanLP TextRank 算法从 chunk 文本中提取关键词，
 * 写入 chunk metadata 供后续关键词精确匹配召回使用。
 * <p>
 * HanLP TextRank 基于词共现图，无需外部语料，适合时政材料的冷启动场景。
 */
@Slf4j
@Service
public class KeywordsExtractionService {

    /**
     * 从 chunk 文本中提取关键词并写入 metadata
     * <p>
     * 如果文本过短（< 20 字符），跳过提取以避免无意义的关键词。
     *
     * @param chunk chunk 文档（原地修改 metadata）
     * @param topN  提取关键词的数量
     */
    public void extract(Document chunk, int topN) {
        String text = chunk.getText();
        if (text == null || text.isBlank()) {
            return;
        }

        // 文本过短时不提取，避免噪音关键词
        if (text.length() < 20) {
            log.debug("chunk 文本过短（{} 字符），跳过关键词提取", text.length());
            return;
        }

        try {
            List<String> keywords = HanLP.extractKeyword(text, topN);

            if (keywords != null && !keywords.isEmpty()) {
                String keywordStr = String.join(",", keywords);
                chunk.getMetadata().put("keywords", keywordStr);
                log.debug("关键词提取完成: {}", keywordStr);
            }
        } catch (Exception e) {
            // 关键词提取失败不应阻塞分块主流程
            log.warn("HanLP 关键词提取失败: {}", e.getMessage());
        }
    }
}

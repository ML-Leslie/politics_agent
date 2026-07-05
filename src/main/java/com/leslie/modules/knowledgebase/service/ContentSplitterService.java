package com.leslie.modules.knowledgebase.service;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import com.leslie.common.config.SplitterConfigProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 语义感知文本分块服务
 * <p>
 * 使用本地轻量级 ONNX 嵌入模型（bge-small-zh-v1.5）进行句子级语义切割：
 * <ol>
 *   <li>按中文标点（。！？；）将文本切分为句子</li>
 *   <li>通过本地 ONNX 模型计算每个句子的 512 维归一化向量</li>
 *   <li>计算相邻句子余弦相似度，找到语义"低谷"作为切割点</li>
 *   <li>在语义切割点之间合并句子，同时满足 chunk 大小约束</li>
 *   <li>可选：对每个 chunk 提取关键词存入 metadata</li>
 * </ol>
 * <p>
 * 注意：本地 ONNX 模型仅用于分块阶段计算句子相似度。
 * 最终的 chunk 向量化仍由阿里云 text-embedding-v3（VectorStore）完成。
 */
@Slf4j
@Service
public class ContentSplitterService {

    private final SplitterConfigProperties config;
    private final KeywordsExtractionService keywordsExtractionService;

    /** ONNX Runtime 环境（全局单例，线程安全） */
    private OrtEnvironment env;
    /** ONNX 推理会话 */
    private OrtSession session;
    /** HuggingFace Tokenizer（bge-small-zh-v1.5 的 tokenizer.json） */
    private HuggingFaceTokenizer tokenizer;
    /** ONNX 模型输出节点名称 */
    private String outputName;

    /** BGE 系列模型的 instruction prefix，用于提升句子表示质量 */
    private static final String BGE_INSTRUCTION_PREFIX = "为这个句子生成表示以用于检索相关文章：";

    /** 中文句子分隔正则：匹配句号、感叹号、问号、分号结尾 */
    private static final Pattern SENTENCE_PATTERN = Pattern.compile("[。！？；]+\\s*");

    /** 最小句子长度（字符数），过滤无效短句 */
    private static final int MIN_SENTENCE_LENGTH = 3;

    public ContentSplitterService(SplitterConfigProperties config,
                                  KeywordsExtractionService keywordsExtractionService) {
        this.config = config;
        this.keywordsExtractionService = keywordsExtractionService;
    }

    /**
     * 初始化 ONNX Runtime 环境、加载模型和 Tokenizer
     */
    @PostConstruct
    public void init() {
        try {
            log.info("开始加载语义分块 ONNX 模型: {}", config.getModelPath());

            // 1. 加载 HuggingFace Tokenizer
            this.tokenizer = HuggingFaceTokenizer.newInstance(Paths.get(config.getTokenizerPath()));
            log.info("Tokenizer 加载成功: {}", config.getTokenizerPath());

            // 2. 创建 ONNX Runtime 环境并加载模型
            this.env = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
            // CPU 模式，不设置 CUDA 选项
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
            this.session = env.createSession(config.getModelPath(), opts);

            // 3. 探测输出节点名称（BGE ONNX 导出通常为 token_embeddings 或 last_hidden_state）
            this.outputName = session.getOutputNames().iterator().next();
            log.info("ONNX 模型加载成功: outputName={}, numInputs={}",
                    outputName, session.getNumInputs());

            // 4. Warmup：跑一次空推理预热 JIT 编译
            warmup();

        } catch (Exception e) {
            log.error("ONNX 语义分块模型初始化失败: modelPath={}", config.getModelPath(), e);
            throw new RuntimeException("无法加载语义分块模型: " + e.getMessage(), e);
        }
    }

    /**
     * 预热 ONNX 推理，触发 JIT 编译
     */
    private void warmup() {
        try {
            String warmupText = BGE_INSTRUCTION_PREFIX + "时政新闻分析";
            float[] embedding = encodeSentence(warmupText);
            log.info("ONNX 模型 warmup 完成, 向量维度={}", embedding.length);
        } catch (Exception e) {
            log.warn("ONNX warmup 失败（不影响正常使用）: {}", e.getMessage());
        }
    }

    /**
     * 释放 ONNX 资源
     */
    @PreDestroy
    public void destroy() {
        try {
            if (session != null) session.close();
            if (env != null) env.close();
            if (tokenizer != null) tokenizer.close();
            log.info("ONNX 资源已释放");
        } catch (Exception e) {
            log.warn("ONNX 资源关闭异常（可忽略）: {}", e.getMessage());
        }
    }

    /**
     * 对文档列表进行语义分块
     *
     * @param documents 输入文档列表
     * @return 分块后的文档列表（每个 chunk 带有 chunk_index 等元数据）
     */
    public List<Document> apply(List<Document> documents) {
        if (documents == null || documents.isEmpty()) {
            log.warn("输入文档列表为空，跳过语义分块");
            return List.of();
        }

        List<Document> allChunks = new ArrayList<>();
        for (Document doc : documents) {
            List<Document> chunks = splitDocument(doc);
            allChunks.addAll(chunks);
        }

        log.info("语义分块完成: 输入文档数={}, 输出chunk数={}", documents.size(), allChunks.size());
        return allChunks;
    }

    // ==================== 分块主流程 ====================

    /**
     * 对单个 Document 执行语义分块
     */
    private List<Document> splitDocument(Document document) {
        String content = document.getText();
        if (content == null || content.isBlank()) {
            log.debug("文档内容为空，跳过");
            return List.of();
        }

        // Step 1: 句子切分
        List<String> sentences = splitSentences(content);
        if (sentences.isEmpty()) {
            log.debug("未切分出有效句子");
            return List.of();
        }
        // 单句文档直接返回
        if (sentences.size() == 1) {
            return List.of(createChunk(document, List.of(sentences.get(0)), 0));
        }

        log.info("句子切分完成: 总句数={}", sentences.size());

        // Step 2: 批量计算句向量（带 BGE instruction prefix）
        float[][] embeddings = computeSentenceEmbeddings(sentences);

        // Step 3: 计算相邻句子余弦相似度序列
        double[] similarities = computeSimilaritySequence(embeddings);
        log.info("相似度计算完成: 范围=[{}, {}], 均值={}",
                Arrays.stream(similarities).min().orElse(0),
                Arrays.stream(similarities).max().orElse(0),
                Arrays.stream(similarities).average().orElse(0));

        // Step 4: 寻找语义低谷作为切割点
        List<Integer> splitPoints = findSplitPoints(similarities, sentences.size());
        log.info("切割点: {} (共{}个)", splitPoints, splitPoints.size());

        // Step 5: 按切割点构建 chunk
        return buildChunks(document, sentences, splitPoints);
    }

    // ==================== Step 1: 句子切分 ====================

    /**
     * 按中文标点将文本切分为句子列表
     * 过滤空白句和过短句（纯标点、< 3 字符等噪音）
     */
    List<String> splitSentences(String text) {
        String[] parts = SENTENCE_PATTERN.split(text);
        List<String> sentences = new ArrayList<>(parts.length);
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            // 过滤纯标点/空白字符组成的"句子"
            if (trimmed.length() < MIN_SENTENCE_LENGTH) continue;
            sentences.add(trimmed);
        }
        return sentences;
    }

    // ==================== Step 2: 句向量计算 ====================

    /**
     * 批量计算句子嵌入向量
     * 逐句 tokenize 后统一 padding 到最大长度，一次 ONNX 推理完成
     *
     * @return float[sentenceCount][embeddingDim] 归一化后的句向量数组
     */
    private float[][] computeSentenceEmbeddings(List<String> sentences) {
        int n = sentences.size();
        log.debug("开始计算句向量: 共 {} 句", n);

        // 1. 逐句 tokenize，添加 BGE instruction prefix
        Encoding[] encodings = new Encoding[n];
        int maxLen = 0;
        for (int i = 0; i < n; i++) {
            String text = BGE_INSTRUCTION_PREFIX + sentences.get(i);
            encodings[i] = tokenizer.encode(text);
            maxLen = Math.max(maxLen, (int) encodings[i].getIds().length);
        }

        // 2. Padding 到统一长度，构建批量输入
        long[][] inputIds = new long[n][maxLen];
        long[][] attentionMask = new long[n][maxLen];
        long[][] tokenTypeIds = new long[n][maxLen];

        for (int i = 0; i < n; i++) {
            Encoding enc = encodings[i];
            long[] ids = enc.getIds();
            long[] mask = enc.getAttentionMask();
            long[] typeIds = enc.getTypeIds();

            // 复制实际 token
            System.arraycopy(ids, 0, inputIds[i], 0, ids.length);
            System.arraycopy(mask, 0, attentionMask[i], 0, mask.length);
            System.arraycopy(typeIds, 0, tokenTypeIds[i], 0, typeIds.length);
            // 剩余位置自动为 0（padding）
        }

        // 3. ONNX 推理
        try (OnnxTensor inputIdsTensor = OnnxTensor.createTensor(env, inputIds);
             OnnxTensor attentionMaskTensor = OnnxTensor.createTensor(env, attentionMask);
             OnnxTensor tokenTypeIdsTensor = OnnxTensor.createTensor(env, tokenTypeIds);
             OrtSession.Result result = session.run(
                     Map.of("input_ids", inputIdsTensor,
                            "attention_mask", attentionMaskTensor,
                            "token_type_ids", tokenTypeIdsTensor))) {

            // 输出 shape: [batchSize, seqLen, hiddenDim]
            float[][][] hiddenStates = (float[][][]) result.get(0).getValue();

            // 4. Mean Pooling + L2 Normalize
            float[][] embeddings = new float[n][];
            for (int i = 0; i < n; i++) {
                embeddings[i] = meanPoolWithMask(hiddenStates[i], attentionMask[i]);
                normalize(embeddings[i]);
            }

            return embeddings;

        } catch (Exception e) {
            log.error("ONNX 推理失败: {} 句, maxLen={}", n, maxLen, e);
            throw new RuntimeException("句向量计算失败: " + e.getMessage(), e);
        }
    }

    /**
     * 对单个句子编码（用于 warmup）
     */
    private float[] encodeSentence(String text) {
        Encoding encoding = tokenizer.encode(text);
        long[] ids = encoding.getIds();
        long[] mask = encoding.getAttentionMask();
        long[] typeIds = encoding.getTypeIds();
        int seqLen = ids.length;

        long[][] inputIds = new long[1][seqLen];
        long[][] attentionMask = new long[1][seqLen];
        long[][] tokenTypeIds = new long[1][seqLen];
        inputIds[0] = ids;
        attentionMask[0] = mask;
        tokenTypeIds[0] = typeIds;

        try (OnnxTensor idsTensor = OnnxTensor.createTensor(env, inputIds);
             OnnxTensor maskTensor = OnnxTensor.createTensor(env, attentionMask);
             OnnxTensor typeIdsTensor = OnnxTensor.createTensor(env, tokenTypeIds);
             OrtSession.Result result = session.run(
                     Map.of("input_ids", idsTensor,
                            "attention_mask", maskTensor,
                            "token_type_ids", typeIdsTensor))) {

            float[][][] hiddenStates = (float[][][]) result.get(0).getValue();
            float[] embedding = meanPoolWithMask(hiddenStates[0], mask);
            normalize(embedding);
            return embedding;
        } catch (Exception e) {
            throw new RuntimeException("句子编码失败", e);
        }
    }

    /**
     * Mean Pooling：对 token 维度求平均，使用 attention_mask 忽略 padding 位置
     */
    private float[] meanPoolWithMask(float[][] tokenEmbeddings, long[] attentionMask) {
        int seqLen = tokenEmbeddings.length;
        int hiddenDim = tokenEmbeddings[0].length;
        float[] pooled = new float[hiddenDim];
        int validTokens = 0;

        for (int i = 0; i < seqLen; i++) {
            if (attentionMask[i] == 0) continue; // 跳过 padding
            validTokens++;
            for (int j = 0; j < hiddenDim; j++) {
                pooled[j] += tokenEmbeddings[i][j];
            }
        }

        if (validTokens == 0) return pooled; // 极端情况，返回零向量

        for (int j = 0; j < hiddenDim; j++) {
            pooled[j] /= validTokens;
        }
        return pooled;
    }

    /**
     * L2 归一化，使向量模长为 1（余弦相似度计算的前提）
     */
    private void normalize(float[] vec) {
        double sumSq = 0;
        for (float v : vec) {
            sumSq += (double) v * v;
        }
        double norm = Math.sqrt(sumSq);
        if (norm > 1e-8) {
            for (int i = 0; i < vec.length; i++) {
                vec[i] = (float) (vec[i] / norm);
            }
        }
    }

    // ==================== Step 3: 余弦相似度序列 ====================

    /**
     * 计算相邻句子对的余弦相似度
     *
     * @param embeddings L2 归一化后的句向量 [n][dim]
     * @return 相似度序列 [n-1]，sim[i] = cos(vec_i, vec_{i+1})
     */
    private double[] computeSimilaritySequence(float[][] embeddings) {
        int n = embeddings.length;
        if (n < 2) return new double[0];

        double[] similarities = new double[n - 1];
        for (int i = 0; i < n - 1; i++) {
            similarities[i] = cosineSimilarity(embeddings[i], embeddings[i + 1]);
        }
        return similarities;
    }

    /**
     * 余弦相似度（向量已 L2 归一化，直接点积即可）
     */
    private double cosineSimilarity(float[] a, float[] b) {
        double dot = 0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
        }
        // 归一化后点积即为 cosine，但 clamp 到 [-1, 1] 防止浮点误差
        return Math.max(-1.0, Math.min(1.0, dot));
    }

    // ==================== Step 4: 语义低谷检测 ====================

    /**
     * 在相似度序列中寻找语义低谷作为切割点
     * <p>
     * 算法：
     * <ol>
     *   <li>找出所有相似度低于阈值的句子间隙（候选切割点）</li>
     *   <li>合并间距小于 minChunkSentences 的相邻切割点（避免过度切割）</li>
     *   <li>对超过 maxChunkSentences / maxChunkChars 的长区间进行强制切割</li>
     * </ol>
     *
     * @param similarities  相邻句子相似度序列 [n-1]
     * @param totalSentences 总句子数
     * @return 切割点索引列表（切割点在索引 i 的句子之后，表示 sentences[0..i] 为一组）
     */
    List<Integer> findSplitPoints(double[] similarities, int totalSentences) {
        double threshold = config.getSimilarityThreshold();
        int minSentences = config.getMinChunkSentences();
        int maxSentences = config.getMaxChunkSentences();

        log.info("语义分割阈值为：{}",threshold);

        // 1. 收集语义低谷候选（相似度低于阈值的位置）
        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < similarities.length; i++) {
            if (similarities[i] < threshold) {
                candidates.add(i);
            }
        }

        if (candidates.isEmpty()) {
            log.info("没有明显语义转折，按 maxChunkSentences 强制均分");
            return forceSplitByMaxSize(totalSentences, maxSentences);
        }

        // 2. 合并相邻候选（间距 < minSentences 的合并为最后一个）
        List<Integer> merged = new ArrayList<>();
        merged.add(candidates.get(0));
        for (int i = 1; i < candidates.size(); i++) {
            int prev = merged.get(merged.size() - 1);
            // 如果与上一个切割点的间距太小，则用当前替换上一个（向后移动切割点）
            if (candidates.get(i) - prev < minSentences) {
                merged.set(merged.size() - 1, candidates.get(i));
            } else {
                merged.add(candidates.get(i));
            }
        }

        // 3. 对于合并后间距仍然超过 maxSentences 的区间，插入强制切割点
        List<Integer> finalPoints = new ArrayList<>();
        int prev = -1; // 上一个切割点索引，-1 表示起点
        for (int p : merged) {
            int gap = p - prev;
            if (gap > maxSentences) {
                // 在过长区间内均匀插入强制切割点
                int numSplits = gap / maxSentences;
                for (int k = 1; k <= numSplits; k++) {
                    int forcedPoint = prev + k * maxSentences;
                    if (forcedPoint < p) {
                        finalPoints.add(forcedPoint);
                    }
                }
            }
            finalPoints.add(p);
            prev = p;
        }
        // 处理最后一个区间到末尾
        int lastGap = totalSentences - 1 - prev;
        if (lastGap > maxSentences) {
            int numSplits = lastGap / maxSentences;
            for (int k = 1; k <= numSplits; k++) {
                int forcedPoint = prev + k * maxSentences;
                if (forcedPoint < totalSentences - 1) {
                    finalPoints.add(forcedPoint);
                }
            }
        }

        return finalPoints;
    }

    /**
     * 无语义转折时的兜底策略：按最大句子数均分
     */
    private List<Integer> forceSplitByMaxSize(int totalSentences, int maxSentences) {
        List<Integer> points = new ArrayList<>();
        for (int i = maxSentences - 1; i < totalSentences - 1; i += maxSentences) {
            points.add(i);
        }
        return points;
    }

    // ==================== Step 5: Chunk 构建 ====================

    /**
     * 按切割点将句子拼接为 chunk
     */
    private List<Document> buildChunks(Document original, List<String> sentences, List<Integer> splitPoints) {
        List<Document> chunks = new ArrayList<>();
        int chunkIndex = 0;
        int sentenceStart = 0;

        for (int splitPoint : splitPoints) {
            // 当前 chunk 包含 sentences[sentenceStart..splitPoint]
            List<String> chunkSentences = sentences.subList(sentenceStart, splitPoint + 1);
            if (!chunkSentences.isEmpty()) {
                chunks.add(createChunk(original, chunkSentences, chunkIndex++));
            }
            sentenceStart = splitPoint + 1;
        }

        // 最后一个 chunk：剩余所有句子
        if (sentenceStart < sentences.size()) {
            List<String> remaining = sentences.subList(sentenceStart, sentences.size());
            if (!remaining.isEmpty()) {
                chunks.add(createChunk(original, remaining, chunkIndex));
            }
        }

        return chunks;
    }

    /**
     * 创建单个 chunk Document
     */
    private Document createChunk(Document original, List<String> sentences, int chunkIndex) {
        String chunkContent = String.join("。", sentences) + "。";
        int charCount = chunkContent.length();

        Document chunk = new Document(chunkContent);

        // 继承原文档的元数据
        chunk.getMetadata().putAll(original.getMetadata());

        // 添加 chunk 级别元数据
        chunk.getMetadata().put("chunk_index", String.valueOf(chunkIndex));
        chunk.getMetadata().put("chunk_sentence_count", String.valueOf(sentences.size()));
        chunk.getMetadata().put("chunk_char_count", String.valueOf(charCount));

        // 提取关键词（如果启用）
        if (config.isEnableKeywordExtraction()) {
            try {
                keywordsExtractionService.extract(chunk, config.getKeywordTopN());
            } catch (Exception e) {
                log.warn("关键词提取失败: chunkIndex={}, error={}", chunkIndex, e.getMessage());
            }
        }

        return chunk;
    }
}

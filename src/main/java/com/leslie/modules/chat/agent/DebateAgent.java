package com.leslie.modules.chat.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leslie.modules.chat.config.DebateProperties;
import com.leslie.modules.chat.model.DebateResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 多角度辩论 Agent
 * <p>
 * 由 Orchestrator 通过 Tool Calling 触发，接收辩论维度列表，
 * 并行启动 N 个 PerspectiveThinker 从各自角度深度推理，
 * 最后由 Synthesizer 汇总共识与分歧。
 * </p>
 * <p>
 * 架构：发散探索 → 收敛综合（Divergent Exploration → Convergent Synthesis）
 * </p>
 * <p>
 * Phase 2 预留：交叉审阅（enableCrossReview=true 时，
 * Thinker 在首轮后会看到其他角度的分析并补充修正）。
 * </p>
 */
@Service
@Slf4j
public class DebateAgent {

    /** Thinker 系统提示词模板：{0}=维度名称, {1}=背景信息, {2}=用户问题 */
    private static final String THINKER_PROMPT_TEMPLATE = """
            你是时政分析平台的 **{0}** 视角分析专家。

            ## 任务
            仅从 **{0}** 的角度深度分析以下问题。把你的分析限定在这个维度内，
            深挖该维度下的关键因素、逻辑链和潜在影响，不要试图覆盖其他维度。

            ## 背景信息
            {1}

            ## 待分析问题
            {2}

            ## 分析要求
            1. **深度优先**：只聚焦{0}，挖深挖透，不要面面俱到
            2. **论据驱动**：每个观点需要具体的逻辑链支撑，不要空泛表态
            3. **区分事实与推断**：明确标注哪些是基于给定信息的事实陈述，哪些是分析推演
            4. **承认不确定性**：该角度下存在多种可能性时，列出各自成立的条件
            5. **点出信息缺口**：该角度下还有什么值得关注但尚未覆盖的点

            ## 输出格式
            请以结构化方式输出你的分析，包含以下部分：
            - 核心判断（一句话）
            - 关键论据（2-4条，每条含逻辑链）
            - 不确定性/争议点（如有）
            - 信息缺口（该角度下还未覆盖但值得关注的点）""";

    /** Synthesizer 系统提示词 */
    private static final String SYNTHESIZER_PROMPT = """
            你是时政分析平台的综合分析专家（Synthesizer）。
            你的任务是汇总多个视角专家的独立分析，提炼共识与分歧。

            ## 输入
            你会收到：
            - 用户原始问题
            - 多个视角的分析（每个视角由一位专家独立完成，互不干扰）

            ## 输出格式
            必须返回纯净 JSON（无 markdown 标记）：
            {
              "synthesis": "综合摘要（一段话，概括各视角的核心发现）",
              "consensusPoints": ["各视角都认可的共识点1", "共识点2"],
              "divergencePoints": ["各视角存在分歧的点1", "分歧点2"]
            }

            ## 综合原则
            - 共识：多个视角独立得出相似结论 → 高可信度
            - 分歧：不同视角得出相反结论 → 标注为争议点，不要强行统一
            - 互补：不同视角覆盖了问题的不同侧面 → 在摘要中串联起来""";

    private final ChatClient.Builder chatClientBuilder;
    private final DebateProperties props;
    private final ObjectMapper objectMapper;
    private final ExecutorService executor;

    public DebateAgent(ChatClient.Builder chatClientBuilder,
                       DebateProperties props) {
        this.chatClientBuilder = chatClientBuilder;
        this.props = props;
        this.objectMapper = new ObjectMapper();
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
        log.info("DebateAgent 初始化完成: thinkerModel={}, synthesizerModel={}, maxParallel={}, crossReview={}",
                props.thinkerModel(), props.synthesizerModel(),
                props.maxParallelThinkers(), props.enableCrossReview());
    }

    /**
     * 执行多角度辩论
     *
     * @param question       用户原始问题
     * @param dimensions     辩论维度列表（Orchestrator 指定）
     * @param backgroundInfo 已有背景信息（KB 检索 + 联网搜索结果）
     * @return 结构化辩论结果
     */
    public DebateResult debate(String question, List<String> dimensions, String backgroundInfo) {
        // 防御：维度为空或单维度时不需要辩论
        if (dimensions == null || dimensions.isEmpty()) {
            log.warn("Orchestrator 未指定辩论维度，跳过");
            return new DebateResult(List.of(), "未指定辩论维度", List.of(), List.of(), 0);
        }

        // 数量限制
        int effectiveCount = Math.min(dimensions.size(), props.maxParallelThinkers());
        List<String> effectiveDimensions = dimensions.subList(0, effectiveCount);
        if (dimensions.size() > props.maxParallelThinkers()) {
            log.warn("维度数 {} 超过 maxParallelThinkers {}，截断为前 {} 个",
                    dimensions.size(), props.maxParallelThinkers(), effectiveCount);
        }

        String bg = backgroundInfo != null && !backgroundInfo.isBlank() ? backgroundInfo : "（无额外背景信息）";

        log.info("DebateAgent 开始: question={}, dimensions={}, backgroundLength={}",
                question, effectiveDimensions, bg.length());

        // ============ Round 1: 并行独立思考 ============
        List<CompletableFuture<DebateResult.PerspectiveAnalysis>> futures = new ArrayList<>();
        for (String dim : effectiveDimensions) {
            futures.add(CompletableFuture
                    .supplyAsync(() -> thinkFromPerspective(dim, question, bg), executor)
                    .orTimeout(120, TimeUnit.SECONDS)
                    .exceptionally(ex -> fallbackAnalysis(dim, ex))
            );
        }

        List<DebateResult.PerspectiveAnalysis> round1Results = futures.stream()
                .map(CompletableFuture::join)
                .toList();

        log.info("Round 1 完成: {} 个视角分析已收集", round1Results.size());

        // ============ Round 2: 交叉审阅（Phase 2 预留） ============
        List<DebateResult.PerspectiveAnalysis> finalResults = round1Results;
        int roundsUsed = 1;

        if (props.enableCrossReview() && effectiveCount >= 2) {
            // TODO Phase 2: 每个 Thinker 审阅其他角度的分析后补充修正
            log.debug("交叉审阅已启用但尚未实现（Phase 2），跳过");
        }

        // ============ Synthesizer: 汇总共识与分歧 ============
        SynthesizerOutput synth = synthesize(question, finalResults);

        return new DebateResult(
                finalResults,
                synth.synthesis,
                synth.consensusPoints,
                synth.divergencePoints,
                roundsUsed
        );
    }

    /**
     * 单个视角的深度思考（独立 ChatClient 调用）
     */
    private DebateResult.PerspectiveAnalysis thinkFromPerspective(String dimension, String question, String backgroundInfo) {
        String systemPrompt = THINKER_PROMPT_TEMPLATE
                .replace("{0}", dimension)
                .replace("{1}", backgroundInfo)
                .replace("{2}", question);

        log.info("  Thinker [{}] 开始推理...", dimension);
        long start = System.currentTimeMillis();

        try {
            String response = chatClientBuilder.build().prompt()
                    .system(systemPrompt)
                    .user("请从" + dimension + "的角度进行深度分析。")
                    .options(OpenAiChatOptions.builder()
                            .model(props.thinkerModel())
                            .temperature(props.thinkerTemperature())
                            .build())
                    .call()
                    .content();

            long elapsed = System.currentTimeMillis() - start;
            log.info("  Thinker [{}] 完成, 耗时={}ms, 输出长度={}", dimension, elapsed,
                    response != null ? response.length() : 0);

            String analysis = response != null ? response : "（未生成分析）";
            String confidence = assessConfidence(analysis);

            return new DebateResult.PerspectiveAnalysis(dimension, analysis, confidence);

        } catch (Exception e) {
            log.error("  Thinker [{}] 推理失败: {}", dimension, e.getMessage());
            throw new RuntimeException("Thinker [" + dimension + "] 失败: " + e.getMessage(), e);
        }
    }

    /**
     * Thinker 失败时的回退分析
     */
    private DebateResult.PerspectiveAnalysis fallbackAnalysis(String dimension, Throwable ex) {
        log.warn("  Thinker [{}] 使用回退分析, 原因: {}", dimension, ex.getMessage());
        return new DebateResult.PerspectiveAnalysis(
                dimension,
                "【分析失败】该视角推理过程中出现异常：" + ex.getMessage(),
                "LOW"
        );
    }

    /**
     * 简易置信度评估：基于输出长度和关键词
     */
    private String assessConfidence(String analysis) {
        if (analysis == null || analysis.isBlank()) return "LOW";
        if (analysis.length() < 100) return "LOW";
        if (analysis.length() < 300) return "MEDIUM";
        return "HIGH";
    }

    /**
     * Synthesizer：汇总所有视角分析，提取共识与分歧
     */
    private SynthesizerOutput synthesize(String question, List<DebateResult.PerspectiveAnalysis> analyses) {
        // 构建 Synthesizer 的输入
        StringBuilder analysesText = new StringBuilder();
        for (int i = 0; i < analyses.size(); i++) {
            var a = analyses.get(i);
            analysesText.append("### ").append(i + 1).append(". ").append(a.dimension()).append("\n");
            analysesText.append(a.analysis()).append("\n\n");
        }

        String userPrompt = "## 用户问题\n" + question + "\n\n"
                + "## 各视角分析\n" + analysesText + "\n"
                + "请汇总以上分析，提取共识与分歧。直接返回JSON，不要markdown代码块。";

        log.info("Synthesizer 开始汇总 {} 个视角...", analyses.size());

        try {
            String response = chatClientBuilder.build().prompt()
                    .system(SYNTHESIZER_PROMPT)
                    .user(userPrompt)
                    .options(OpenAiChatOptions.builder()
                            .model(props.synthesizerModel())
                            .temperature(0.3)
                            .build())
                    .call()
                    .content();

            Map<String, Object> map = parseJson(response);
            if (map != null) {
                String synthesis = str(map, "synthesis");
                @SuppressWarnings("unchecked")
                List<String> consensus = (List<String>) map.getOrDefault("consensusPoints", List.of());
                @SuppressWarnings("unchecked")
                List<String> divergence = (List<String>) map.getOrDefault("divergencePoints", List.of());
                return new SynthesizerOutput(synthesis, consensus, divergence);
            }

        } catch (Exception e) {
            log.error("Synthesizer 调用失败: {}", e.getMessage());
        }

        // 回退：不做结构化提取，直接拼接
        return new SynthesizerOutput(
                "各视角分析已生成，详见上方各维度分析。",
                List.of(),
                List.of()
        );
    }

    /**
     * 解析 LLM 返回的 JSON（处理 markdown 代码块包裹）
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJson(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            String json = raw.trim();
            if (json.startsWith("```")) {
                json = json.replaceAll("```[a-z]*\\n?", "").replaceAll("```", "").trim();
            }
            int braceIdx = json.indexOf('{');
            if (braceIdx > 0) {
                json = json.substring(braceIdx);
            }
            return objectMapper.readValue(json, Map.class);
        } catch (JsonProcessingException e) {
            log.warn("Synthesizer JSON 解析失败: {}", e.getMessage());
            return null;
        }
    }

    private String str(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v != null ? v.toString() : "";
    }

    /**
     * Synthesizer 的结构化输出
     */
    private record SynthesizerOutput(
            String synthesis,
            List<String> consensusPoints,
            List<String> divergencePoints
    ) {}
}

package com.leslie.modules.chat.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leslie.modules.chat.config.ChatMemoryProperties;
import com.leslie.modules.chat.config.WebSearchProperties;
import com.leslie.modules.chat.model.DiscoveryResult;
import com.leslie.modules.chat.service.WebSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 关联发现 Agent
 * <p>
 * 借鉴 CycleResearcher 的双模型 Critic→Revision 架构：
 * <ul>
 *   <li><b>Searcher</b>：qwen-plus，生成搜索词，规划搜索策略</li>
 *   <li><b>Critic</b>：qwen-turbo（廉价快速），评判搜索结果质量，决定是否继续</li>
 * </ul>
 * 由代码控制迭代循环（最多3轮），不使用 Tool Calling 自动循环，
 * 确保 Searcher 和 Critic 各司其职，避免"自己评判自己"的利益冲突。
 */
@Service
@Slf4j
public class DiscoveryAgent {

    private static final String SEARCHER_PROMPT = """
            你是搜索规划专家(Searcher)。你的任务是根据知识库已有内容和用户问题，
            生成针对性的联网搜索词，以填补知识库的信息缺口。

            ## 输入
            你会收到：
            - 用户问题
            - 知识库已有内容（可能为空）
            - 前几轮的搜索结果摘要和缺口反馈（第一轮为空）

            ## 输出格式
            必须返回纯净 JSON（无 markdown 标记）：
            {
              "coveredByKB": ["KB已覆盖的角度"],
              "gapsFound": ["发现的信息缺口"],
              "searchQueries": ["搜索词1", "搜索词2"]
            }

            ## 搜索词生成原则
            - 每个搜索词应该是简洁的关键词组合（2-6个词），不是完整句子
            - 针对不同缺口生成不同搜索词，避免重复
            - 中英文都可以尝试（英文搜索通常质量更高）
            - 如果前几轮某方向结果不好，本轮换角度/换语言
            - 搜索词要有针对性，不要泛泛而搜""";

    private static final String CRITIC_PROMPT = """
            你是信息质量评判专家(Critic)。你的任务是对联网搜索结果进行严格的质量评判。

            ## 评判维度（每条结果逐一评判）

            1. **权威性**：official(政府/官方) / academic(学术/智库) / news(正规新闻) / blog(个人/自媒体) / unknown
            2. **相关性**：high / medium / low — 是否直接针对用户问题和信息缺口？
            3. **互补性**：true/false — 是否提供了KB没有的新信息？
            4. **时效性**：时政分析优先1年内的来源，超过1年的标记在note中

            ## 丢弃规则
            以下情况必须丢弃（keep=false）：
            - authority=blog 或 unknown 且 relevance=low
            - 内容与KB已有信息高度重复
            - 无法打开的链接或404页面
            - 明显是广告/垃圾内容

            ## 充分性判断
            搜索是否充分？以下情况判定为 insufficient：
            - 保留的高质量结果(keep=true且authority≥news且relevance≥medium) < 3条
            - 存在明显的信息缺口尚未填补
            - 用户问题要求多方观点但目前只有单一立场来源

            ## 输出格式
            必须返回纯净 JSON（无 markdown 标记）：
            {
              "evaluations": [
                {
                  "index": 0,
                  "title": "...",
                  "url": "...",
                  "authority": "news",
                  "relevance": "high",
                  "isComplementary": true,
                  "keep": true,
                  "note": "简洁评语"
                }
              ],
              "sufficient": true,
              "refinedSuggestions": ["如果不够，建议换什么角度搜索"],
              "overallAssessment": "本轮质量总结一句话"
            }""";

    private final ChatClient searcherClient;
    private final ChatClient criticClient;
    private final WebSearchService webSearchService;
    private final WebSearchProperties props;
    private final ObjectMapper objectMapper;

    public DiscoveryAgent(ChatClient.Builder chatClientBuilder,
                           WebSearchService webSearchService,
                           WebSearchProperties props) {
        this.webSearchService = webSearchService;
        this.props = props;
        this.objectMapper = new ObjectMapper();

        // Searcher: 用主模型 (qwen-plus)，需要推理能力来规划搜索策略
        this.searcherClient = chatClientBuilder
                .defaultSystem(SEARCHER_PROMPT)
                .build();

        // Critic: 用快速廉价模型 (qwen-turbo)，评判任务不需要太强推理
        this.criticClient = chatClientBuilder
                .defaultSystem(CRITIC_PROMPT)
                .build();

        log.info("DiscoveryAgent 初始化完成: backend={}, maxRounds={}, resultsPerRound={}",
                props.backend(), props.maxRounds(), props.resultsPerRound());
    }

    /**
     * 执行关联发现 — 程序化控制 Searcher → webSearch → Critic → Reflect 循环
     */
    public DiscoveryResult discover(String kbContext, String userQuestion) {
        log.info("DiscoveryAgent 开始: question={}", userQuestion);

        List<DiscoveryResult.CuratedSource> allKeptSources = new ArrayList<>();
        List<String> coveredByKB = new ArrayList<>();
        List<String> gapsFound = new ArrayList<>();
        List<String> gapsFilled = new ArrayList<>();

        String previousFeedback = "";  // 上轮 Critic 的反馈，喂给下轮 Searcher
        int round;
        int totalDiscarded = 0;
        int totalFound = 0;

        for (round = 1; round <= props.maxRounds(); round++) {
            log.info("  DiscoveryAgent 第{}轮搜索", round);

            // 1. Searcher: 分析缺口，生成搜索词
            List<String> queries = generateSearchQueries(kbContext, userQuestion, previousFeedback);
            if (queries.isEmpty()) {
                log.info(" Searcher 未生成搜索词，结束循环");
                break;
            }
            // 更新缺口分析（取最后一轮 Searcher 的分析）
            // 实际会在循环结束后从最终 Critic 结果中提取

            // 2. 执行联网搜索
            List<WebSearchService.RawSearchResult> rawResults = new ArrayList<>();
            for (String query : queries) {
                List<WebSearchService.RawSearchResult> batch = webSearchService.search(query, props.resultsPerRound());
                rawResults.addAll(batch);
            }
            // 去重（按 URL）
            rawResults = deduplicateByUrl(rawResults);
            totalFound += rawResults.size();

            if (rawResults.isEmpty()) {
                previousFeedback = "本轮搜索未返回任何结果，请更换搜索词或搜索源";
                continue;
            }

            // Critic: 评判质量
            CriticResult criticResult = evaluateQuality(rawResults, userQuestion, kbContext);
            int keptThisRound = 0;
            for (CriticResult.Evaluation eval : criticResult.evaluations) {
                if (eval.keep && eval.index < rawResults.size()) {
                    var raw = rawResults.get(eval.index);
                    allKeptSources.add(new DiscoveryResult.CuratedSource(
                            raw.title(), raw.url(), raw.snippet(),
                            eval.authority, eval.relevance,
                            eval.isComplementary, eval.note
                    ));
                    keptThisRound++;
                } else {
                    totalDiscarded++;
                }
            }

            log.info("  Critic 评判完成: found={}, kept={}, discarded={}, sufficient={}",
                    rawResults.size(), keptThisRound,
                    rawResults.size() - keptThisRound, criticResult.sufficient);

            // 更新缺口追踪
            if (criticResult.sufficient && !criticResult.gapsJustFilled.isEmpty()) {
                gapsFilled.addAll(criticResult.gapsJustFilled);
            }

            // 4. Reflect: 够了就停
            if (criticResult.sufficient) {
                log.info("  Critic 判定信息充分，结束搜索循环");
                break;
            }

            // 不够 → 准备反馈给下轮 Searcher
            previousFeedback = String.format(
                    "前%d轮已尝试搜索词: %s。Critic反馈: %s。精炼建议: %s",
                    round, String.join(", ", queries),
                    criticResult.overallAssessment,
                    String.join("; ", criticResult.refinedSuggestions)
            );
        }

        // 汇总
        DiscoveryResult.QualitySummary quality = new DiscoveryResult.QualitySummary(
                totalFound, allKeptSources.size(), totalDiscarded,
                allKeptSources.isEmpty() ? "未找到可靠增量信息" : "经过Searcher→Critic→Reflect " + round + "轮迭代筛选"
        );

        // 从最后一轮的 Critic 结果提取缺口分析（如果前几轮有记录的话）
        DiscoveryResult.GapAnalysis gapAnalysis = new DiscoveryResult.GapAnalysis(
                coveredByKB.isEmpty() ? (kbContext != null && !kbContext.isBlank() ? List.of("KB已有相关内容") : List.of("KB无相关内容")) : coveredByKB,
                gapsFound,
                gapsFilled
        );

        log.info("DiscoveryAgent 完成: {}轮搜索, 保留{}条, 丢弃{}条", round, allKeptSources.size(), totalDiscarded);
        return new DiscoveryResult(allKeptSources, quality, gapAnalysis, round);
    }

    /**
     * Searcher 阶段：调 LLM 生成搜索词
     */
    private List<String> generateSearchQueries(String kbContext, String userQuestion, String previousFeedback) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("## 用户问题\n").append(userQuestion).append("\n\n");
        prompt.append("## 知识库已有内容\n");
        if (kbContext != null && !kbContext.isBlank()) {
            prompt.append(kbContext);
        } else {
            prompt.append("（无相关内容）");
        }
        prompt.append("\n\n");
        if (!previousFeedback.isEmpty()) {
            prompt.append("## 前几轮搜索反馈\n").append(previousFeedback).append("\n\n");
        }
        prompt.append("请分析KB缺口并生成搜索词。直接返回JSON，不要markdown代码块。");

        try {
            String response = searcherClient.prompt()
                    .user(prompt.toString())
                    .options(OpenAiChatOptions.builder()
                            .model(props.searcherModel())
                            .temperature(0.4)
                            .build())
                    .call()
                    .content();

            Map<String, Object> map = parseJson(response);
            if (map == null) {
                log.warn("Searcher JSON 解析失败，回退到关键词提取");
                return fallbackQueries(userQuestion);
            }

            @SuppressWarnings("unchecked")
            List<String> queries = (List<String>) map.getOrDefault("searchQueries", List.of());
            if (queries.isEmpty()) {
                return fallbackQueries(userQuestion);
            }

            log.info("  Searcher 生成{}个搜索词: {}", queries.size(), queries);
            return queries;
        } catch (Exception e) {
            log.error("Searcher 调用失败: {}", e.getMessage());
            return fallbackQueries(userQuestion);
        }
    }

    /**
     * 搜索 + Critic 评判
     */
    private CriticResult evaluateQuality(List<WebSearchService.RawSearchResult> rawResults,
                                          String userQuestion, String kbContext) {
        // 构建用于评判的文本
        StringBuilder resultsText = new StringBuilder();
        for (int i = 0; i < rawResults.size(); i++) {
            var r = rawResults.get(i);
            resultsText.append("[").append(i).append("] ").append(r.title()).append("\n");
            resultsText.append("    URL: ").append(r.url()).append("\n");
            resultsText.append("    摘要: ").append(r.snippet()).append("\n\n");
        }

        StringBuilder prompt = new StringBuilder();
        prompt.append("## 用户问题\n").append(userQuestion).append("\n\n");
        prompt.append("## 知识库已有内容\n");
        prompt.append(kbContext != null && !kbContext.isBlank() ? kbContext : "（无）");
        prompt.append("\n\n");
        prompt.append("## 待评判的搜索结果\n").append(resultsText).append("\n");
        prompt.append("请逐条评判并返回JSON。直接返回JSON，不要markdown代码块。");

        try {
            String response = criticClient.prompt()
                    .user(prompt.toString())
                    .options(OpenAiChatOptions.builder()
                            .model(props.criticModel())
                            .temperature(0.1)
                            .build())
                    .call()
                    .content();

            Map<String, Object> map = parseJson(response);
            if (map == null) {
                return fallbackCritic(rawResults);
            }

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> evalList = (List<Map<String, Object>>) map.getOrDefault("evaluations", List.of());
            List<CriticResult.Evaluation> evaluations = new ArrayList<>();
            for (Map<String, Object> e : evalList) {
                evaluations.add(new CriticResult.Evaluation(
                        ((Number) e.getOrDefault("index", -1)).intValue(),
                        str(e, "title"),
                        str(e, "url"),
                        str(e, "authority"),
                        str(e, "relevance"),
                        bool(e, "isComplementary"),
                        bool(e, "keep"),
                        str(e, "note")
                ));
            }

            boolean sufficient = Boolean.TRUE.equals(map.get("sufficient"));
            @SuppressWarnings("unchecked")
            List<String> refinedSuggestions = (List<String>) map.getOrDefault("refinedSuggestions", List.of());
            @SuppressWarnings("unchecked")
            List<String> gapsJustFilled = (List<String>) map.getOrDefault("gapsJustFilled", List.of());
            String overallAssessment = str(map, "overallAssessment");

            return new CriticResult(evaluations, sufficient, refinedSuggestions, gapsJustFilled, overallAssessment);
        } catch (Exception e) {
            log.error("Critic 调用失败: {}", e.getMessage());
            return fallbackCritic(rawResults);
        }
    }

    /**
     * Searcher JSON 解析失败时的回退：用用户问题作搜索词
     */
    private List<String> fallbackQueries(String userQuestion) {
        if (userQuestion.length() <= 30) {
            return List.of(userQuestion);
        }
        return List.of(userQuestion.substring(0, 30));
    }

    /**
     * Critic 调用失败时的回退：全部保留
     */
    private CriticResult fallbackCritic(List<WebSearchService.RawSearchResult> rawResults) {
        List<CriticResult.Evaluation> evals = new ArrayList<>();
        for (int i = 0; i < rawResults.size(); i++) {
            evals.add(new CriticResult.Evaluation(i, rawResults.get(i).title(), rawResults.get(i).url(),
                    "unknown", "medium", true, true, "Critic调用失败，默认保留"));
        }
        return new CriticResult(evals, true, List.of(), List.of(), "评判服务异常，所有结果默认保留");
    }

    /**
     * 按 URL 去重
     */
    private List<WebSearchService.RawSearchResult> deduplicateByUrl(List<WebSearchService.RawSearchResult> results) {
        Set<String> seen = new HashSet<>();
        List<WebSearchService.RawSearchResult> unique = new ArrayList<>();
        for (var r : results) {
            if (seen.add(r.url())) {
                unique.add(r);
            }
        }
        return unique;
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
            log.warn("JSON 解析失败: {}", e.getMessage());
            return null;
        }
    }

    private String str(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v != null ? v.toString() : "";
    }

    private boolean bool(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof Boolean b ? b : false;
    }

    /**
     * Critic 阶段的返回值
     */
    record CriticResult(
            List<Evaluation> evaluations,
            boolean sufficient,
            List<String> refinedSuggestions,
            List<String> gapsJustFilled,
            String overallAssessment
    ) {
        record Evaluation(
                int index, String title, String url,
                String authority, String relevance,
                boolean isComplementary, boolean keep, String note
        ) {}
    }
}

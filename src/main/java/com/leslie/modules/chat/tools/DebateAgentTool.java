package com.leslie.modules.chat.tools;

import com.leslie.modules.chat.agent.DebateAgent;
import com.leslie.modules.chat.model.DebateResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 多角度辩论 Agent 的 Tool 包装器
 * <p>
 * 将 DebateAgent 暴露为 Orchestrator 可调用的 function calling 工具。
 * Orchestrator 的 LLM 在判断问题需要多角度分析时自主调用此工具，
 * 指定辩论维度，内部由 DebateAgent 并行启动 N 个 PerspectiveThinker 执行深度推理。
 */
@Component
@Slf4j
public class DebateAgentTool {

    private final DebateAgent debateAgent;

    public DebateAgentTool(DebateAgent debateAgent) {
        this.debateAgent = debateAgent;
    }

    /**
     * 从多个角度对问题进行深度辩论分析。
     * <p>
     * 内部并行启动多个思考者（PerspectiveThinker），每个从指定角度独立深度推理，
     * 最后由 Synthesizer 汇总各视角的共识与分歧。
     *
     * @param question       用户的原始问题
     * @param dimensions     辩论维度列表，由 Orchestrator 根据问题性质决定
     * @param backgroundInfo 已有背景信息（KB 检索 + 联网搜索结果）
     * @return 格式化的多角度辩论分析结果
     */
    @Tool(name = "debateFromMultiplePerspectives",
            description = """
                    从多个角度对问题进行深度辩论分析。当以下情况时调用：
                    1. 问题涉及多方利益博弈，需要从不同立场审视
                    2. 问题可从多个学科维度（经济/政治/社会/外交等）分别切入
                    3. 存在明显争议，需要呈现正反双方或多方观点
                    4. 用户要求"全面分析"、"多角度看待"或类似表述

                    你需要自己决定辩论的维度列表。常见的维度切分方式：
                    - 学科维度：经济影响、政治博弈、社会反响、外交关系、军事安全
                    - 利益相关方：支持方观点、反对方观点、中立方观点
                    - 地域维度：国内视角、国际视角、特定国家/地区立场
                    - 时间维度：短期影响（1年内）、中期趋势（1-3年）、长期展望（3年以上）

                    内部会并行启动多个思考者，每个专注一个角度进行深度推理，
                    最后汇总共识与分歧。""")
    public String debateFromMultiplePerspectives(
            @ToolParam(description = "用户的原始问题") String question,
            @ToolParam(description = """
                    辩论维度列表，每个维度是一个角度名称。
                    例如：["经济影响", "政治博弈", "社会反响"]
                    或：["支持方观点", "反对方观点"]
                    或：["国内视角", "国际视角"]""")
            List<String> dimensions,
            @ToolParam(description = "已有背景信息（KB检索+联网搜索结果），直接将之前工具返回的内容传入即可")
            String backgroundInfo
    ) {
        log.info("Orchestrator 调用 debateFromMultiplePerspectives: question={}, dimensions={}, bgLength={}",
                question, dimensions, backgroundInfo != null ? backgroundInfo.length() : 0);

        DebateResult result = debateAgent.debate(question, dimensions, backgroundInfo);
        String formatted = result.toContextText();

        log.info("debateFromMultiplePerspectives 完成: perspectives={}, consensus={}, divergence={}",
                result.perspectives() != null ? result.perspectives().size() : 0,
                result.consensusPoints() != null ? result.consensusPoints().size() : 0,
                result.divergencePoints() != null ? result.divergencePoints().size() : 0);

        return formatted;
    }
}

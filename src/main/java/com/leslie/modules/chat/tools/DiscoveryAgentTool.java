package com.leslie.modules.chat.tools;

import com.leslie.modules.chat.agent.DiscoveryAgent;
import com.leslie.modules.chat.model.DiscoveryResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * 关联发现 Agent 的 Tool 包装器
 * <p>
 * 将 DiscoveryAgent 暴露为 Orchestrator 可调用的 function calling 工具。
 * Orchestrator 的 LLM 在判断 KB 检索结果不足时自主调用此工具，
 * 内部由 DiscoveryAgent 执行多轮搜索+评判的 agent 循环。
 */
@Component
@Slf4j
public class DiscoveryAgentTool {

    private final DiscoveryAgent discoveryAgent;

    public DiscoveryAgentTool(DiscoveryAgent discoveryAgent) {
        this.discoveryAgent = discoveryAgent;
    }

    /**
     * 联网搜索知识库未覆盖的增量信息。
     * <p>
     * 此工具内部会自主评判来源质量、筛选低质信息、精炼搜索策略，
     * 只返回经过质量验证的高价值增量内容。
     *
     * @param kbContext    检索 Agent 从知识库召回的内容（直接传入 searchKnowledgeBase 的返回结果）
     * @param userQuestion 用户的原始问题
     * @return 经过筛选和评判的增量信息（含来源URL、权威性标注、KB缺口分析）
     */
    @Tool(name = "discoverFromWeb",
            description = """
                    联网搜索知识库中未覆盖的最新信息。当以下情况时自动调用：
                    1. 知识库检索结果覆盖不足或不够新
                    2. 用户明确问最新进展/最新动态
                    3. 需要在知识库之外验证某些信息
                    4. 需要不同来源/不同角度的信息补充
                    内部会自动评判来源质量，丢弃低权威+低相关的来源，只返回高质量增量信息。""")
    public String discoverFromWeb(
            @ToolParam(description = "知识库检索到的相关内容（直接将 searchKnowledgeBase 的返回结果传入即可，如果KB无相关内容传空字符串）")
            String kbContext,
            @ToolParam(description = "用户的原始问题") String userQuestion
    ) {
        log.info("Orchestrator 调用 discoverFromWeb: question={}, kbContextLength={}",
                userQuestion, kbContext != null ? kbContext.length() : 0);

        DiscoveryResult result = discoveryAgent.discover(kbContext, userQuestion);
        String formatted = result.toContextText();

        log.info("discoverFromWeb 完成: kept={}, discarded={}, roundsUsed={}",
                result.quality() != null ? result.quality().kept() : 0,
                result.quality() != null ? result.quality().discarded() : 0,
                result.roundsUsed());

        return formatted;
    }
}

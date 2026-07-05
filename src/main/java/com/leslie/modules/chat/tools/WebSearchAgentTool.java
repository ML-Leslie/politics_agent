package com.leslie.modules.chat.tools;

import com.leslie.modules.chat.config.WebSearchProperties;
import com.leslie.modules.chat.service.WebSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * DiscoveryAgent 的内部联网搜索工具
 * <p>
 * 仅供 DiscoveryAgent 的 ChatClient 调用，不直接暴露给 Orchestrator。
 * Orchestrator 通过 {@link DiscoveryAgentTool} 间接使用。
 */
@Component
@Slf4j
public class WebSearchAgentTool {

    private final WebSearchService webSearchService;
    private final WebSearchProperties props;

    public WebSearchAgentTool(WebSearchService webSearchService, WebSearchProperties props) {
        this.webSearchService = webSearchService;
        this.props = props;
    }

    /**
     * 执行联网搜索
     *
     * @param query 搜索词（请用简洁的关键词组合，中英文均可）
     * @return 格式化的搜索结果
     */
    @Tool(name = "webSearch",
            description = """
                    联网搜索指定关键词。每次调用传入一个搜索词。
                    建议使用简洁的关键词组合，例如"中美贸易 最新政策 2025"。
                    如果中文结果不理想，可以尝试英文搜索词。""")
    public String webSearch(
            @ToolParam(description = "搜索关键词") String query
    ) {
        List<WebSearchService.RawSearchResult> results = webSearchService.search(query, props.resultsPerRound());

        if (results.isEmpty()) {
            return "搜索 '" + query + "' 未返回结果。请尝试更换搜索词或搜索源。";
        }

        return results.stream()
                .map(r -> String.format("[%d] %s\n    URL: %s\n    摘要: %s",
                        results.indexOf(r) + 1, r.title(), r.url(), r.snippet()))
                .collect(Collectors.joining("\n\n"));
    }
}

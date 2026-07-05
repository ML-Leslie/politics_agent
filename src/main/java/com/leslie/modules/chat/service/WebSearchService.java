package com.leslie.modules.chat.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpUtil;
import com.leslie.modules.chat.config.WebSearchProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 联网搜索服务
 * <p>
 * 默认使用 DuckDuckGo HTML 搜索（免费，无需 API Key）。
 * 也可配置 SearXNG 自部署实例以获得更好的中文搜索效果。
 */
@Service
@Slf4j
public class WebSearchService {

    /** DuckDuckGo HTML 搜索端点 */
    private static final String DDG_HTML_URL = "https://html.duckduckgo.com/html/";

    /** 解析 DuckDuckGo HTML 结果的简单正则（提取链接标题 + 摘要 + URL） */
    private static final Pattern RESULT_PATTERN = Pattern.compile(
            "<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>([^<]+)</a>.*?<a[^>]*class=\"result__snippet\"[^>]*>([^<]+)</a>",
            Pattern.DOTALL
    );

    private final WebSearchProperties props;

    public WebSearchService(WebSearchProperties props) {
        this.props = props;
    }

    /**
     * 执行一次搜索
     *
     * @param query 搜索词
     * @param count 期望结果数
     * @return 搜索结果列表
     */
    public List<RawSearchResult> search(String query, int count) {
        return switch (props.backend().toUpperCase()) {
            case "SEARXNG" -> searchSearXNG(query, count);
            default -> searchDuckDuckGo(query, count);
        };
    }

    /**
     * DuckDuckGo HTML 搜索
     */
    private List<RawSearchResult> searchDuckDuckGo(String query, int count) {
        List<RawSearchResult> results = new ArrayList<>();
        try {
            String url = DDG_HTML_URL + "?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
            String html = HttpUtil.get(url, 10000);

            Matcher m = RESULT_PATTERN.matcher(html);
            int found = 0;
            while (m.find() && found < count) {
                String rawUrl = m.group(1);
                // DuckDuckGo 的链接是重定向格式，提取真实 URL
                String cleanUrl = extractRealUrl(rawUrl);
                String title = m.group(2).replaceAll("<[^>]+>", "").trim();
                String snippet = m.group(3).replaceAll("<[^>]+>", "").trim();

                if (StrUtil.isNotBlank(title) && StrUtil.isNotBlank(cleanUrl)) {
                    results.add(new RawSearchResult(title, cleanUrl, snippet, "DuckDuckGo"));
                    found++;
                }
            }
            log.info("联网搜索 DuckDuckGo: query={}, 命中={}", query, results.size());
        } catch (Exception e) {
            log.error("DuckDuckGo 搜索失败: query={}, error={}", query, e.getMessage());
        }
        return results;
    }

    /**
     * SearXNG JSON API 搜索（自部署实例）
     */
    private List<RawSearchResult> searchSearXNG(String query, int count) {
        List<RawSearchResult> results = new ArrayList<>();
        try {
            String baseUrl = StrUtil.isNotBlank(props.searxngBaseUrl())
                    ? props.searxngBaseUrl() : "http://localhost:8088";
            String url = baseUrl + "/search?format=json&q="
                    + URLEncoder.encode(query, StandardCharsets.UTF_8);
            String json = HttpUtil.get(url, 15000);

            // 简单 JSON 提取（避免引入额外 JSON 依赖，用已有的 Jackson 反序列化）
            // 手工提取 title/url/snippet 字段
            results = extractSearXNGResults(json, count);
            log.info("联网搜索 SearXNG: query={}, 命中={}", query, results.size());
        } catch (Exception e) {
            log.error("SearXNG 搜索失败: query={}, error={}", query, e.getMessage());
        }
        return results;
    }

    private List<RawSearchResult> extractSearXNGResults(String json, int count) {
        List<RawSearchResult> results = new ArrayList<>();
        // 用简单正则从 JSON 中提取 results 数组的元素
        Pattern p = Pattern.compile("\"title\"\\s*:\\s*\"([^\"]+)\"[^}]*\"url\"\\s*:\\s*\"([^\"]+)\"[^}]*\"content\"\\s*:\\s*\"([^\"]+)\"");
        Matcher m = p.matcher(json);
        int found = 0;
        while (m.find() && found < count) {
            results.add(new RawSearchResult(
                    unescapeJson(m.group(1)),
                    unescapeJson(m.group(2)),
                    unescapeJson(m.group(3)),
                    "SearXNG"
            ));
            found++;
        }
        return results;
    }

    /** DuckDuckGo 重定向 URL → 真实 URL */
    private String extractRealUrl(String ddgUrl) {
        if (ddgUrl == null) return null;
        // 形如 //duckduckgo.com/l/?uddg=https://example.com&...
        int uddgIdx = ddgUrl.indexOf("uddg=");
        if (uddgIdx >= 0) {
            String decoded = ddgUrl.substring(uddgIdx + 5);
            int ampIdx = decoded.indexOf('&');
            if (ampIdx > 0) decoded = decoded.substring(0, ampIdx);
            return cn.hutool.core.util.URLUtil.decode(decoded);
        }
        return ddgUrl;
    }

    private String unescapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\\"", "\"").replace("\\n", "\n").replace("\\t", "\t").replace("\\\\", "\\");
    }

    /**
     * 原始搜索结果
     */
    public record RawSearchResult(String title, String url, String snippet, String source) {}
}

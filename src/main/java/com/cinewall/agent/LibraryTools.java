package com.cinewall.agent;

import com.cinewall.library.WatchHistoryService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 「问片库」用的工具：模型通过它拿真实数据，不能凭记忆答。
 *
 * <p>每个工具都返回已经裁剪过的短结构——工具结果要回填进上下文，越短越省钱。
 */
@Component
public class LibraryTools {

    private final LibraryRetriever retriever;
    private final WatchHistoryService history;

    public LibraryTools(LibraryRetriever retriever, WatchHistoryService history) {
        this.retriever = retriever;
        this.history = history;
    }

    public record Brief(long id, String title, Integer year, String type, Double rating,
                        List<String> genres, String overview) {
    }

    @Tool(description = "按关键词在用户片库里搜索影片，返回匹配的条目（最多 10 条）。名词、演员名、类型词都可以当关键词。")
    public List<Brief> searchLibrary(
            @ToolParam(description = "搜索关键词，比如片名片段、类型（科幻/悬疑）、年份") String keyword) {
        String k = keyword == null ? "" : keyword.trim();
        return retriever.all().stream()
                .filter(c -> k.isEmpty()
                        || (c.title() != null && c.title().contains(k))
                        || (c.overview() != null && c.overview().contains(k))
                        || c.genres().contains(k)
                        || String.valueOf(c.year()).equals(k))
                .limit(10)
                .map(LibraryTools::toBrief)
                .toList();
    }

    @Tool(description = "按评分从高到低列出片库里的影片（只包含有评分的）。回答'评分最高''最好看的'这类问题用它。")
    public List<Brief> topRated(
            @ToolParam(description = "返回几部，最多 10") int limit) {
        int n = Math.min(Math.max(limit, 1), 10);
        return retriever.all().stream()
                .filter(c -> c.rating() != null)
                .sorted((a, b) -> Double.compare(b.rating(), a.rating()))
                .limit(n)
                .map(LibraryTools::toBrief)
                .toList();
    }

    @Tool(description = "统计用户片库：总数量、电影/剧集各多少、平均评分、年代分布、最常见的类型。")
    public Map<String, Object> libraryStats() {
        List<LibraryRetriever.Candidate> all = retriever.all();
        long movies = all.stream().filter(c -> "MOVIE".equals(c.type())).count();
        double avg = all.stream().filter(c -> c.rating() != null)
                .mapToDouble(LibraryRetriever.Candidate::rating).average().orElse(0);
        Map<String, Long> byGenre = all.stream()
                .flatMap(c -> c.genres().stream())
                .collect(Collectors.groupingBy(g -> g, Collectors.counting()));
        List<Map.Entry<String, Long>> topGenres = byGenre.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(5).toList();
        Integer minYear = all.stream().map(LibraryRetriever.Candidate::year)
                .filter(y -> y != null).min(Integer::compare).orElse(null);
        Integer maxYear = all.stream().map(LibraryRetriever.Candidate::year)
                .filter(y -> y != null).max(Integer::compare).orElse(null);
        return Map.of(
                "总数", all.size(),
                "电影数", movies,
                "剧集数", all.size() - movies,
                "平均评分", Math.round(avg * 10) / 10.0,
                "年份范围", (minYear == null ? "?" : minYear) + "-" + (maxYear == null ? "?" : maxYear),
                "常见类型", topGenres.stream()
                        .map(e -> e.getKey() + "(" + e.getValue() + ")").toList());
    }

    @Tool(description = "用户最近看过的片子（带进度），用来回答'我上次看到哪了'这类问题。")
    public List<Map<String, Object>> recentWatch() {
        return history.recent(10).stream()
                .map(r -> Map.<String, Object>of(
                        "片名", r.title() == null ? "" : r.title(),
                        "季集", (r.season() == null ? "" : "第" + r.season() + "季")
                                + (r.episode() == null ? "" : "第" + r.episode() + "集"),
                        "看到", Math.round(r.positionMs() / 60000.0) + " 分钟",
                        "总时长", r.durationMs() > 0 ? Math.round(r.durationMs() / 60000.0) + " 分钟" : "未知"))
                .toList();
    }

    private static Brief toBrief(LibraryRetriever.Candidate c) {
        return new Brief(c.id(), c.title(), c.year(), c.type(), c.rating(), c.genres(),
                c.overview() == null ? "" : c.overview());
    }
}
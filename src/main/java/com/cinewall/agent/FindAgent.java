package com.cinewall.agent;

import com.cinewall.ai.AiConfigResolver;
import com.cinewall.ai.ChatClientFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 「AI 找剧」的重排 + 推荐理由：把召回的候选交给模型挑，并说清为什么适合你。
 *
 * <p>这是 RAG 里的 <b>重排 / 生成</b> 阶段。模型只能从给定候选里选，
 * 不允许自己编片名——编了前端也点不进详情。
 */
@Service
public class FindAgent {

    private static final Logger log = LoggerFactory.getLogger(FindAgent.class);

    private final AiConfigResolver resolver;
    private final ChatClientFactory factory;
    private final LibraryRetriever retriever;

    public FindAgent(AiConfigResolver resolver, ChatClientFactory factory, LibraryRetriever retriever) {
        this.resolver = resolver;
        this.factory = factory;
        this.retriever = retriever;
    }

    public record Pick(long id, String reason) {
    }

    public record Rerank(List<Pick> picks, String summary) {
    }

    private static final String SYSTEM = """
            你在帮用户从他的私人片库里挑片看。

            规则：
            1. 只能从给定的候选里选，禁止编造片名。
            2. 按"用户想看的"挑最多 5 部，宁缺毋滥；候选里没有合适的就少给或不给。
            3. 每部的理由要具体：提类型、年代、评分或简介里的点，不要写"很精彩"这种空话。
            4. 理由控制在 30 字以内。
            5. summary 是一句话总评（30 字以内），没有合适候选时说明原因。

            只输出 JSON：{"picks":[{"id":123,"reason":"..."}],"summary":"..."}
            """;

    public Rerank rerank(String query, List<LibraryRetriever.Candidate> candidates) {
        if (candidates.isEmpty()) {
            return new Rerank(List.of(), "片库里没有符合条件的片子");
        }
        if (!resolver.resolve().enabled()) {
            // 没有 AI 时退化成"按评分排序"，至少还能用
            List<Pick> fallback = candidates.stream().limit(5)
                    .map(c -> new Pick(c.id(), c.genres().isEmpty() ? "" : String.join(" / ", c.genres())))
                    .toList();
            return new Rerank(fallback, "未启用 AI，按评分排序展示");
        }
        try {
            AiConfigResolver.Effective effective = resolver.resolve();
            ChatClient client = factory.create(effective.baseUrl(), effective.apiKey(), effective.model());
            Rerank result = client.prompt()
                    .system(SYSTEM)
                    .user(buildPrompt(query, candidates))
                    .call()
                    .entity(Rerank.class);
            if (result == null || result.picks() == null || result.picks().isEmpty()) {
                return new Rerank(List.of(), "没找到合适的，换个说法试试？");
            }
            // 过滤掉模型编出来的 id（不在候选里的直接丢弃）
            var validIds = candidates.stream().map(LibraryRetriever.Candidate::id).toList();
            List<Pick> clean = result.picks().stream()
                    .filter(p -> validIds.contains(p.id()))
                    .limit(5)
                    .toList();
            return new Rerank(clean, result.summary() == null ? "" : result.summary());
        } catch (Exception e) {
            log.warn("找剧重排失败：{}", e.getMessage());
            List<Pick> fallback = candidates.stream().limit(5)
                    .map(c -> new Pick(c.id(), "评分 " + (c.rating() == null ? "未知" : c.rating())))
                    .toList();
            return new Rerank(fallback, "AI 暂时不可用，先按评分推荐");
        }
    }

    private static String buildPrompt(String query, List<LibraryRetriever.Candidate> candidates) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户想找：").append(query).append("\n\n候选：\n");
        for (LibraryRetriever.Candidate c : candidates) {
            sb.append("- id=").append(c.id())
                    .append(" | ").append(c.title())
                    .append(" | ").append(c.year() == null ? "年份未知" : c.year())
                    .append(" | ").append(c.type().equals("MOVIE") ? "电影" : "剧集")
                    .append(" | ").append(c.genres().isEmpty() ? "类型未知" : String.join("/", c.genres()))
                    .append(" | 评分 ").append(c.rating() == null ? "未知" : c.rating())
                    .append(" | ").append(c.overview())
                    .append('\n');
        }
        return sb.toString();
    }

    /** 把 id 映射回卡片信息，供前端渲染 */
    public List<LibraryRetriever.Candidate> byIds(List<Long> ids) {
        return retriever.all().stream().filter(c -> ids.contains(c.id())).toList();
    }
}
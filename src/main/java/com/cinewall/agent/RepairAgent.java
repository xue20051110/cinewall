package com.cinewall.agent;

import com.cinewall.ai.AiConfigResolver;
import com.cinewall.ai.ChatClientFactory;
import com.cinewall.library.MediaFile;
import com.cinewall.library.MediaItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 片库管家 agent 的"决策"部分：给定一个未识别的条目，让模型自己决定查什么、选哪个。
 *
 * <p>注意这里只做<strong>提议</strong>，不写库——写库要用户确认后才由 {@link RepairService#apply} 执行。
 * 这样即使模型瞎猜，也不会污染片库。
 */
@Service
public class RepairAgent {

    private static final Logger log = LoggerFactory.getLogger(RepairAgent.class);

    private final AiConfigResolver resolver;
    private final ChatClientFactory factory;
    private final RepairTools tools;

    public RepairAgent(AiConfigResolver resolver, ChatClientFactory factory, RepairTools tools) {
        this.resolver = resolver;
        this.factory = factory;
        this.tools = tools;
    }

    /** 模型的裁决结果 */
    public record Decision(Long tmdbId, String title, Integer year, Double confidence, String reason) {
        static Decision none(String reason) {
            return new Decision(null, null, null, 0.0, reason);
        }

        boolean usable() {
            return tmdbId != null && tmdbId > 0;
        }
    }

    public boolean enabled() {
        return resolver.resolve().enabled();
    }

    private static final String SYSTEM = """
            你是影视片库整理助手。用户的媒体库里有一条识别失败的条目，你要判断它在 TMDB 上是哪一部作品。

            规则：
            1. 只能通过 searchTmdb 工具查证，禁止凭记忆直接给答案。
            2. 先用最可能的片名搜；结果不对就换关键词（去掉副标题、试试原名、加年份）再搜，最多 3 次。
            3. 文件名里的分辨率、字幕组、编码、语言标记都不是片名的一部分，要忽略。
            4. 如果文件夹名明显是片名而文件名不像，用文件夹名去搜。
            5. 拿不准就给低置信度，不要硬猜；宁可返回 null。
            6. 剧集和电影不能混：文件带集号（S01E01、第5集）时只能选 tv。

            最终只输出 JSON，字段：
            tmdbId（选中的 TMDB 编号，拿不准填 null）、
            title（选中的中文名）、
            year（年份）、
            confidence（0 到 1 的小数）、
            reason（一句话说明为什么选它，20 字以内）。
            """;

    /**
     * 让模型对一条记录给出建议。
     *
     * @param item  条目
     * @param files 该条目的文件（用来判断电影/剧集、提取目录线索）
     */
    public Decision plan(MediaItem item, List<MediaFile> files) {
        if (!enabled()) {
            return Decision.none("未启用 AI，请先在设置里填写 API Key");
        }
        String user = describe(item, files);
        Decision decision = ask(user);
        // 第一次没结论：把文件夹线索单独强调一遍再试一次（模型常见的失败原因是只盯着文件名）
        if (!decision.usable()) {
            Decision retry = ask(user + "\n\n补充：上面这些信息里，文件夹名往往比文件名更接近片名，"
                    + "请只用文件夹名再搜一次。");
            if (retry.usable()) {
                return retry;
            }
            return decision.usable() ? decision : retry;
        }
        return decision;
    }

    private Decision ask(String userText) {
        try {
            AiConfigResolver.Effective effective = resolver.resolve();
            ChatClient client = factory.create(effective.baseUrl(), effective.apiKey(), effective.model());
            Decision decision = client.prompt()
                    .system(SYSTEM)
                    .user(userText)
                    .tools(tools)
                    .call()
                    .entity(Decision.class);
            if (decision == null) {
                return Decision.none("模型没有返回结果");
            }
            double confidence = decision.confidence() == null ? 0.0 : decision.confidence();
            return new Decision(decision.tmdbId(), decision.title(), decision.year(),
                    Math.max(0, Math.min(1, confidence)),
                    decision.reason() == null ? "" : decision.reason());
        } catch (Exception e) {
            log.warn("agent 决策失败：{}", e.getMessage());
            return Decision.none("AI 调用失败：" + e.getMessage());
        }
    }

    /** 把条目的可见信息整理成一段人话，交给模型 */
    private static String describe(MediaItem item, List<MediaFile> files) {
        StringBuilder sb = new StringBuilder();
        sb.append("条目当前标题：").append(item.getTitle() == null ? "（未知）" : item.getTitle()).append('\n');

        MediaFile first = files.isEmpty() ? null : files.get(0);
        if (first != null) {
            boolean hasEpisode = files.stream().anyMatch(f -> f.getEpisode() != null || f.getSeason() != null);
            sb.append("看起来是：").append(hasEpisode ? "剧集（有集号）" : "电影或单集资源").append('\n');
            if (first.getPath() != null) {
                sb.append("文件路径：").append(first.getPath()).append('\n');
            }
            sb.append("文件数：").append(files.size()).append('\n');
            long size = first.getSize();
            if (size > 0) {
                sb.append("单个文件大小：").append(size / 1024 / 1024).append(" MB\n");
            }
        }

        sb.append("文件名示例：\n");
        files.stream().limit(5).forEach(f -> {
            sb.append("  - ").append(f.getFileName());
            if (f.getSeason() != null || f.getEpisode() != null) {
                sb.append("（S").append(f.getSeason() == null ? "?" : f.getSeason())
                        .append("E").append(f.getEpisode() == null ? "?" : f.getEpisode()).append("）");
            }
            sb.append('\n');
        });
        return sb.toString();
    }
}
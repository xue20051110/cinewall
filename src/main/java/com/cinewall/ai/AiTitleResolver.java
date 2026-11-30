package com.cinewall.ai;

import com.cinewall.metadata.MetadataCandidate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * LLM 兜底：只在规则识别失败时介入。
 *
 * <p>两个动作，都要求结构化 JSON 输出（温度 0，可复现）：
 * <ol>
 *   <li><b>改写</b>：把被"防和谐"改乱的标题还原成 2-3 个可能的正式片名</li>
 *   <li><b>选择</b>：从 TMDB 候选池里挑出正确条目（不让模型自由生成，避免幻觉）</li>
 * </ol>
 *
 * <p>配置来源见 {@link AiConfigResolver}：环境变量优先，其次网页上填的加密配置。
 */
@Service
public class AiTitleResolver {

    private static final Logger log = LoggerFactory.getLogger(AiTitleResolver.class);

    private final AiConfigResolver resolver;
    private final ChatClientFactory chatClientFactory;
    private final AtomicInteger calls = new AtomicInteger();

    public AiTitleResolver(AiConfigResolver resolver, ChatClientFactory chatClientFactory) {
        this.resolver = resolver;
        this.chatClientFactory = chatClientFactory;
    }

    public boolean enabled() {
        return resolver.resolve().enabled();
    }

    public void resetBudget() {
        calls.set(0);
    }

    public boolean budgetLeft() {
        return calls.get() < resolver.maxCallsPerScan();
    }

    public record TitleSuggestions(List<String> titles) {
    }

    public record IdChoice(Long tmdbId, Double confidence) {
    }

    private ChatClient client() {
        AiConfigResolver.Effective effective = resolver.resolve();
        if (!effective.enabled()) {
            return null;
        }
        return chatClientFactory.create(effective.baseUrl(), effective.apiKey(), effective.model());
    }

    /**
     * 把脏标题还原成几个可能的正式片名。
     */
    public List<String> suggestTitles(String rawTitle, Integer year, String context) {
        ChatClient chat = client();
        if (chat == null || !budgetLeft()) {
            return List.of();
        }
        calls.incrementAndGet();
        try {
            // 注意：不要用 prompt().user(模板) —— Spring AI 会把 { } 当模板占位符，
            // 我们的 JSON 示例里全是花括号，直接抛 "template string is not valid"。
            String prompt = """
                    文件名：%s
                    路径线索：%s
                    年份：%s

                    给出最多 3 个最可能的正式片名（中文名优先，也可以给原名）。
                    只输出 JSON，格式为 {"titles":["片名1","片名2"]}。
                    如果完全无法判断，输出 {"titles":[]}。"""
                    .formatted(rawTitle,
                            context == null ? "" : context,
                            year == null ? "未知" : String.valueOf(year));

            TitleSuggestions result = AiCalls.withTimeout(Duration.ofSeconds(25), () -> chat.prompt()
                    .system("""
                            你是中文影视资源识别助手。用户会给你一个被改乱的文件名或目录名
                            （例如防和谐插字、谐音替换、空格拆字、纯编号）。
                            你要根据常见的中文影视作品名，还原出最可能的正式片名。
                            只输出 JSON，不要解释。""")
                    .messages(new UserMessage(prompt))
                    .call()
                    .entity(TitleSuggestions.class), null);

            if (result == null || result.titles() == null) {
                return List.of();
            }
            return result.titles().stream()
                    .filter(t -> t != null && !t.isBlank())
                    .limit(3)
                    .toList();
        } catch (Exception e) {
            log.warn("AI suggestTitles failed for [{}]: {}", rawTitle, e.getMessage());
            return List.of();
        }
    }

    /**
     * 从候选池里挑一个（让模型做选择题，而不是填空题）。
     */
    public Optional<IdChoice> pick(String rawTitle, List<MetadataCandidate> pool) {
        ChatClient chat = client();
        if (chat == null || !budgetLeft() || pool.isEmpty()) {
            return Optional.empty();
        }
        calls.incrementAndGet();
        try {
            StringBuilder options = new StringBuilder();
            for (MetadataCandidate c : pool.stream().limit(12).toList()) {
                options.append("- id=").append(c.externalId()).append(" | ").append(c.title());
                if (c.originalTitle() != null && !c.originalTitle().isBlank()) {
                    options.append(" / ").append(c.originalTitle());
                }
                if (c.year() != null) {
                    options.append(" | ").append(c.year());
                }
                if (c.overview() != null && !c.overview().isBlank()) {
                    options.append(" | ").append(c.overview(), 0, Math.min(60, c.overview().length()));
                }
                options.append('\n');
            }

            String prompt = """
                    原始文件名：%s

                    候选：
                    %s

                    如果某一条明显对应，输出 {"tmdbId":<id>,"confidence":<0到1>}；
                    如果都不像，输出 {"tmdbId":0,"confidence":0}。"""
                    .formatted(rawTitle, options);

            IdChoice choice = AiCalls.withTimeout(Duration.ofSeconds(25), () -> chat.prompt()
                    .system("""
                            你是影视条目匹配助手。用户给你一个原始文件名和一组 TMDB 候选，
                            你要判断哪一条最可能是这个文件对应的作品。
                            只输出 JSON，不要解释。""")
                    .messages(new UserMessage(prompt))
                    .call()
                    .entity(IdChoice.class), null);

            if (choice == null || choice.tmdbId() == null || choice.tmdbId() == 0L) {
                return Optional.empty();
            }
            return Optional.of(choice);
        } catch (Exception e) {
            log.warn("AI pick failed for [{}]: {}", rawTitle, e.getMessage());
            return Optional.empty();
        }
    }
}
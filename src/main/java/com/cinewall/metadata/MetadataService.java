package com.cinewall.metadata;

import com.cinewall.config.AppProperties;
import com.cinewall.library.MatchStatus;
import com.cinewall.library.MediaType;
import com.cinewall.scan.ParsedName;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 把"文件名解析结果"变成"元数据条目"：搜索 → 打分 → 决定置信度。
 *
 * <p>这是整个项目最值得打磨的地方。M2 会在这里插入 LLM 兜底：
 * 只在 score 落在灰区时才调用大模型，并把人工纠正结果沉淀成 few-shot 样本。
 */
@Service
public class MetadataService {

    private static final Logger log = LoggerFactory.getLogger(MetadataService.class);
    private static final Pattern NOISE =
            Pattern.compile("[\\s\\p{Punct}·、，。！？：；“”‘’（）【】《》〈〉—…]+");
    private static final double MATCH_THRESHOLD = 0.62;
    private static final double GUESS_THRESHOLD = 0.45;

    private final MetadataProvider provider;
    private final AppProperties props;
    private final Map<String, MatchResult> cache = new ConcurrentHashMap<>();

    public MetadataService(MetadataProvider provider, AppProperties props) {
        this.provider = provider;
        this.props = props;
    }

    public record MatchResult(MetadataCandidate candidate, MatchStatus status, double score) {
    }

    public MatchResult match(ParsedName parsed) {
        MediaType type = parsed.isEpisode() ? MediaType.SHOW : MediaType.MOVIE;
        String key = normalize(parsed.title()) + "|" + parsed.year() + "|" + type;
        return cache.computeIfAbsent(key, k -> doMatch(parsed, type));
    }

    private MatchResult doMatch(ParsedName parsed, MediaType type) {
        if (!props.tmdb().enabled()) {
            return new MatchResult(localFallback(parsed, type), MatchStatus.GUESSED, 0.0);
        }
        List<MetadataCandidate> candidates = provider.search(parsed.title(), parsed.year(), type);
        MetadataCandidate best = null;
        double bestScore = 0;
        for (MetadataCandidate candidate : candidates) {
            double score = score(parsed, candidate);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        if (best == null || bestScore < GUESS_THRESHOLD) {
            log.debug("no confident match for [{}] ({}) best={}", parsed.title(), parsed.year(), bestScore);
            return new MatchResult(null, MatchStatus.UNMATCHED, bestScore);
        }
        MatchStatus status = bestScore >= MATCH_THRESHOLD ? MatchStatus.MATCHED : MatchStatus.GUESSED;
        return new MatchResult(best, status, bestScore);
    }

    private MetadataCandidate localFallback(ParsedName parsed, MediaType type) {
        return new MetadataCandidate(null, parsed.title(), null, parsed.year(),
                "未配置 TMDB API Key，当前展示的是本地文件名解析结果。"
                        + "在环境变量里设置 TMDB_API_KEY 后重新扫描，即可自动获取海报、简介与评分。",
                null, null, null, type);
    }

    private double score(ParsedName parsed, MetadataCandidate candidate) {
        double byTitle = Math.max(
                similarity(parsed.title(), candidate.title()),
                similarity(parsed.title(), candidate.originalTitle()));
        if (parsed.year() != null && candidate.year() != null) {
            int diff = Math.abs(parsed.year() - candidate.year());
            if (diff == 0) {
                byTitle += 0.15;
            } else if (diff <= 1) {
                byTitle += 0.05;
            } else {
                byTitle -= 0.15;
            }
        }
        return Math.max(0, Math.min(1, byTitle));
    }

    private double similarity(String a, String b) {
        String x = normalize(a);
        String y = normalize(b);
        if (x.isEmpty() || y.isEmpty()) {
            return 0;
        }
        if (x.equals(y)) {
            return 1.0;
        }
        if (x.contains(y) || y.contains(x)) {
            return 0.85;
        }
        return dice(x, y);
    }

    private static double dice(String a, String b) {
        if (a.length() < 2 || b.length() < 2) {
            return 0;
        }
        Map<String, Integer> grams = new java.util.HashMap<>();
        for (int i = 0; i < a.length() - 1; i++) {
            grams.merge(a.substring(i, i + 2), 1, Integer::sum);
        }
        int overlap = 0;
        for (int i = 0; i < b.length() - 1; i++) {
            String g = b.substring(i, i + 2);
            Integer count = grams.get(g);
            if (count != null && count > 0) {
                overlap++;
                grams.put(g, count - 1);
            }
        }
        return (2.0 * overlap) / ((a.length() - 1) + (b.length() - 1));
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return NOISE.matcher(value.toLowerCase()).replaceAll("");
    }
}
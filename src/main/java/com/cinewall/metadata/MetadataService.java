package com.cinewall.metadata;

import com.cinewall.config.AppProperties;
import com.cinewall.library.MatchStatus;
import com.cinewall.library.MediaType;
import com.cinewall.scan.ParsedName;
import com.cinewall.scan.TitleNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 把"文件名解析结果"变成"元数据条目"。
 *
 * <p>识别链路（对应网易爆米花那套思路）：
 * <ol>
 *   <li>先查本地映射表 {@link NameMapping}，命中就直接返回（脏名字第二次出现不再联网）</li>
 *   <li>用 {@link TitleNormalizer} 生成多个候选搜索词，并行召回 TMDB</li>
 *   <li>候选池去重后统一打分，选出最优</li>
 *   <li>置信度 ≥ 阈值就写回映射表；灰区留给人工确认（M3）</li>
 * </ol>
 *
 * <p>下一步 M2 会在第 3 步之前插入 LLM 消歧：把候选池 + 脏文件名交给模型选，而不是让它自由生成。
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
    private final NameMappingRepository mappings;
    private final Map<String, MatchResult> cache = new ConcurrentHashMap<>();

    public MetadataService(MetadataProvider provider, AppProperties props, NameMappingRepository mappings) {
        this.provider = provider;
        this.props = props;
        this.mappings = mappings;
    }

    public record MatchResult(MetadataCandidate candidate, MatchStatus status, double score) {
    }

    public MatchResult match(ParsedName parsed) {
        MediaType type = parsed.isEpisode() ? MediaType.SHOW : MediaType.MOVIE;
        String key = rawKey(parsed.title(), type);
        return cache.computeIfAbsent(key, k -> doMatch(parsed, type));
    }

    private MatchResult doMatch(ParsedName parsed, MediaType type) {
        if (!props.tmdb().enabled()) {
            return new MatchResult(localFallback(parsed, type), MatchStatus.GUESSED, 0.0);
        }

        String key = rawKey(parsed.title(), type);

        // 1) 本地映射表：脏名字第二次出现直接命中
        Optional<NameMapping> remembered = mappings.findByRawKey(key);
        if (remembered.isPresent()) {
            NameMapping mapping = remembered.get();
            log.debug("mapping hit: [{}] -> [{}]", parsed.title(), mapping.toCandidate().title());
            return new MatchResult(mapping.toCandidate(), MatchStatus.MATCHED, mapping.getConfidence());
        }

        // 2) 多候选召回
        List<String> queries = TitleNormalizer.queries(parsed.title());
        Map<Long, MetadataCandidate> pool = recall(queries, parsed.year(), type);
        if (pool.isEmpty()) {
            // 年份经常把正确结果过滤掉，去掉年份再试一轮
            pool = recall(queries, null, type);
        }

        // 3) 打分选优
        MetadataCandidate best = null;
        double bestScore = 0;
        for (MetadataCandidate candidate : pool.values()) {
            double score = score(parsed, candidate);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }

        if (best == null || bestScore < GUESS_THRESHOLD) {
            log.debug("no confident match for [{}] ({}) best={} pool={}",
                    parsed.title(), parsed.year(), bestScore, pool.size());
            return new MatchResult(null, MatchStatus.UNMATCHED, bestScore);
        }

        MatchStatus status = bestScore >= MATCH_THRESHOLD ? MatchStatus.MATCHED : MatchStatus.GUESSED;

        // 4) 高置信度写回映射表，下次同名的脏文件不再联网
        if (status == MatchStatus.MATCHED) {
            remember(key, parsed.title(), best, bestScore);
        }
        return new MatchResult(best, status, bestScore);
    }

    private Map<Long, MetadataCandidate> recall(List<String> queries, Integer year, MediaType type) {
        Map<Long, MetadataCandidate> pool = new LinkedHashMap<>();
        for (String query : queries) {
            for (MetadataCandidate candidate : provider.search(query, year, type)) {
                if (candidate != null && candidate.externalId() != null) {
                    pool.putIfAbsent(candidate.externalId(), candidate);
                }
            }
        }
        return pool;
    }

    private void remember(String key, String rawTitle, MetadataCandidate candidate, double confidence) {
        try {
            NameMapping mapping = mappings.findByRawKey(key).orElseGet(() -> new NameMapping(key, rawTitle));
            mapping.apply(candidate, confidence);
            mappings.save(mapping);
        } catch (Exception e) {
            log.warn("failed to persist name mapping for [{}]: {}", rawTitle, e.getMessage());
        }
    }

    private MetadataCandidate localFallback(ParsedName parsed, MediaType type) {
        return new MetadataCandidate(null, parsed.title(), null, parsed.year(),
                "未配置 TMDB API Key，当前展示的是本地文件名解析结果。"
                        + "在环境变量里设置 TMDB_API_KEY 后重新扫描，即可自动获取海报、简介与评分。",
                null, null, null, type);
    }

    private double score(ParsedName parsed, MetadataCandidate candidate) {
        double byTitle = 0;
        for (String query : TitleNormalizer.queries(parsed.title())) {
            byTitle = Math.max(byTitle, Math.max(
                    similarity(query, candidate.title()),
                    similarity(query, candidate.originalTitle())));
        }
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

    private static String rawKey(String title, MediaType type) {
        return normalize(title) + "|" + type;
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return NOISE.matcher(value.toLowerCase()).replaceAll("");
    }
}
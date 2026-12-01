package com.cinewall.metadata;

import com.cinewall.ai.AiTitleResolver;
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
    private final AiTitleResolver ai;
    private final Map<String, MatchResult> cache = new ConcurrentHashMap<>();
    /** 按 query 缓存 TMDB 结果：同一部剧的几十集只会真的搜一次 */
    private final Map<String, List<MetadataCandidate>> searchCache = new ConcurrentHashMap<>();
    private static final int MAX_TITLE_CANDIDATES = 3;
    private static final int MAX_QUERY_VARIANTS = 2;

    public MetadataService(MetadataProvider provider, AppProperties props,
                           NameMappingRepository mappings, AiTitleResolver ai) {
        this.provider = provider;
        this.props = props;
        this.mappings = mappings;
        this.ai = ai;
    }

    /** 每次扫描开始时重置 AI 调用预算，避免一次误配置烧掉额度 */
    public void resetAiBudget() {
        ai.resetBudget();
    }

    /** 配置变了（比如刚填了 key）之后要清缓存，否则会一直返回旧的 UNMATCHED */
    public void clearCaches() {
        cache.clear();
        searchCache.clear();
        ai.resetBudget();
    }

    public record MatchResult(MetadataCandidate candidate, MatchStatus status, double score) {
    }

    public MatchResult match(ParsedName parsed) {
        return match(parsed, List.of(parsed.title()));
    }

    /**
     * @param titleCandidates 标题候选，按可信度从高到低：文件名 → 最近的父目录 → 更远的目录
     */
    public MatchResult match(ParsedName parsed, List<String> titleCandidates) {
        MediaType type = parsed.isEpisode() ? MediaType.SHOW : MediaType.MOVIE;
        List<String> candidates = (titleCandidates == null || titleCandidates.isEmpty())
                ? List.of(parsed.title())
                : titleCandidates;
        String key = rawKey(candidates.get(0), type) + "#" + String.join(",", candidates);
        return cache.computeIfAbsent(key, k -> doMatch(parsed, type, candidates));
    }

    private MatchResult doMatch(ParsedName parsed, MediaType type) {
        return doMatch(parsed, type, List.of(parsed.title()));
    }

    private MatchResult doMatch(ParsedName parsed, MediaType type, List<String> titleCandidates) {
        if (!props.tmdb().enabled()) {
            return new MatchResult(localFallback(parsed, type), MatchStatus.GUESSED, 0.0);
        }

        String key = rawKey(titleCandidates.get(0), type);

        // 1) 本地映射表：脏名字第二次出现直接命中
        Optional<NameMapping> remembered = mappings.findByRawKey(key);
        if (remembered.isPresent()) {
            NameMapping mapping = remembered.get();
            log.debug("mapping hit: [{}] -> [{}]", titleCandidates.get(0), mapping.toCandidate().title());
            return new MatchResult(mapping.toCandidate(), MatchStatus.MATCHED, mapping.getConfidence());
        }

        // 2) 多候选召回：每个标题候选 × 每个清洗变体（数量受限，避免把 TMDB 打爆）
        Map<Long, MetadataCandidate> pool = new LinkedHashMap<>();
        List<String> limitedTitles = titleCandidates.size() > MAX_TITLE_CANDIDATES
                ? titleCandidates.subList(0, MAX_TITLE_CANDIDATES)
                : titleCandidates;
        for (String title : limitedTitles) {
            pool.putAll(recall(TitleNormalizer.queries(title), parsed.year(), type));
        }
        if (pool.isEmpty()) {
            // 去掉年份再试一次（年份写错很常见）
            for (String title : limitedTitles) {
                pool.putAll(recall(TitleNormalizer.queries(title), null, type));
            }
        }
        if (pool.isEmpty()) {
            // 换个类型再试：动画的"剧场版/完结篇"常常在 TMDB 上归到另一边，
            // 比如《进击的巨人 完结篇》既可能是剧集特辑，也可能是电影。
            MediaType alt = type == MediaType.SHOW ? MediaType.MOVIE : MediaType.SHOW;
            for (String title : limitedTitles) {
                pool.putAll(recall(TitleNormalizer.queries(title), parsed.year(), alt));
            }
        }

        // 3) 打分选优（候选越靠后权重越低）
        //    分数接近时用 TMDB 热度裁决：避免"乱文件名刚好撞上一个冷门条目"
        java.util.Map<MetadataCandidate, Double> scored = new java.util.LinkedHashMap<>();
        for (MetadataCandidate candidate : pool.values()) {
            scored.put(candidate, score(parsed, candidate, titleCandidates));
        }
        MetadataCandidate best = null;
        double bestScore = 0;
        if (!scored.isEmpty()) {
            log.debug("scored {} -> {}", titleCandidates,
                    scored.entrySet().stream()
                            .map(e -> e.getKey().title() + "=" + String.format("%.2f", e.getValue())
                                    + "(pop=" + e.getKey().popularity() + ")")
                            .toList());
            final double topScore = scored.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
            bestScore = topScore;
            best = scored.entrySet().stream()
                    .filter(e -> e.getValue() >= topScore - 0.001)
                    .map(java.util.Map.Entry::getKey)
                    .findFirst()
                    .orElse(null);
            // 只有"分数不够确定"时才用热度裁决；标题几乎完全一致（≥0.85）就不该被热度推翻
            if (topScore < 0.85) {
                final double floor = topScore - 0.1;
                MetadataCandidate current = best;
                best = scored.entrySet().stream()
                        .filter(e -> e.getValue() >= floor)
                        .map(java.util.Map.Entry::getKey)
                        .max(java.util.Comparator.comparingDouble(
                                c -> c.popularity() == null ? 0.0 : c.popularity()))
                        .orElse(current);
            }
        }

        // 3.5) 规则不够自信 → 让 LLM 兜底（只有配置了 key 才会走到这里）
        if (bestScore < MATCH_THRESHOLD && ai.enabled()) {
            List<String> guesses = ai.suggestTitles(titleCandidates.get(0), parsed.year(),
                    String.join(" / ", titleCandidates));
            if (!guesses.isEmpty()) {
                log.info("AI 还原标题: {} -> {}", titleCandidates.get(0), guesses);
                for (String guess : guesses) {
                    pool.putAll(recall(TitleNormalizer.queries(guess), parsed.year(), type));
                }
                for (MetadataCandidate candidate : pool.values()) {
                    double score = score(parsed, candidate, titleCandidates);
                    if (score > bestScore) {
                        bestScore = score;
                        best = candidate;
                    }
                }
            }
            if ((best == null || bestScore < MATCH_THRESHOLD) && !pool.isEmpty()) {
                var choice = ai.pick(titleCandidates.get(0), List.copyOf(pool.values()));
                if (choice.isPresent()) {
                    MetadataCandidate picked = pool.get(choice.get().tmdbId());
                    if (picked != null) {
                        log.info("AI 选定条目: {} -> {} (置信度 {})",
                                titleCandidates.get(0), picked.title(), choice.get().confidence());
                        best = picked;
                        bestScore = Math.max(bestScore, 0.9);
                    }
                }
            }
        }

        if (best == null || bestScore < GUESS_THRESHOLD) {
            log.debug("no confident match for {} ({}) best={} pool={}",
                    titleCandidates, parsed.year(), bestScore, pool.size());
            return new MatchResult(null, MatchStatus.UNMATCHED, bestScore);
        }

        MatchStatus status = bestScore >= MATCH_THRESHOLD ? MatchStatus.MATCHED : MatchStatus.GUESSED;

        // 4) 高置信度写回映射表，下次同名的脏文件不再联网
        if (status == MatchStatus.MATCHED) {
            remember(key, titleCandidates.get(0), best, bestScore);
        }
        return new MatchResult(best, status, bestScore);
    }

    private Map<Long, MetadataCandidate> recall(List<String> queries, Integer year, MediaType type) {
        Map<Long, MetadataCandidate> pool = new LinkedHashMap<>();
        int limit = Math.min(queries.size(), MAX_QUERY_VARIANTS);
        for (int i = 0; i < limit; i++) {
            String query = queries.get(i);
            for (MetadataCandidate candidate : search(query, year, type)) {
                if (candidate != null && candidate.externalId() != null) {
                    pool.putIfAbsent(candidate.externalId(), candidate);
                }
            }
            // 命中即停：查询是按可靠度排的，第一类变体有结果就没必要再试后面的，
            // 否则每个候选要打 3 次网络，未匹配的文件会被反复重试，扫描就慢在这里。
            if (!pool.isEmpty()) {
                break;
            }
        }
        return pool;
    }

    private List<MetadataCandidate> search(String query, Integer year, MediaType type) {
        String key = query + "|" + year + "|" + type;
        return searchCache.computeIfAbsent(key, k -> {
            log.debug("tmdb search [{}] year={} type={}", query, year, type);
            return provider.search(query, year, type);
        });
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
                null, null, null, type, null, List.of());
    }

    private double score(ParsedName parsed, MetadataCandidate candidate, List<String> titleCandidates) {
        double byTitle = 0;
        for (int i = 0; i < titleCandidates.size(); i++) {
            // 候选越靠后越不可信：文件名 1.0，最近的目录 0.94，再远递减
            double weight = Math.max(0.7, 1.0 - i * 0.06);
            for (String query : TitleNormalizer.queries(titleCandidates.get(i))) {
                byTitle = Math.max(byTitle, weight * Math.max(
                        similarity(query, candidate.title()),
                        similarity(query, candidate.originalTitle())));
            }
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
        // 连上映日期都没有的条目，多半是 TMDB 里的重复/占位条目，压一压分数
        byTitle += candidate.year() == null ? -0.08 : 0.02;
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
            // "包含"只有在两边体量接近时才算命中：
            // 否则 "19 借物少女艾莉缇" 会因为包含 "19" 而命中一部叫《19》的电影。
            int min = Math.min(x.length(), y.length());
            int max = Math.max(x.length(), y.length());
            if (min >= 3 && min * 2 >= max) {
                return 0.85;
            }
            return 0;
        }
        // 极短字符串做模糊匹配毫无意义："36完" 和 "36" 的 dice 相似度有 0.67，
        // 足以越过匹配阈值，把一集电视剧认成一部叫《36》的电影。
        if (x.length() < 3 || y.length() < 3) {
            return 0;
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
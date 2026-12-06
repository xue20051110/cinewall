package com.cinewall.agent;

import com.cinewall.library.MediaFileRepository;
import com.cinewall.library.MediaItem;
import com.cinewall.library.MediaItemRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 片库检索：把用户的一句话变成候选列表。
 *
 * <p>这是 RAG 里的 <b>召回</b> 阶段。当前用词法（关键词 + 类型 + 年代 + 评分）打分，
 * 没有用向量——因为 DeepSeek 不提供 embedding 接口，本地也没装模型。
 * 结构上留好了替换点：把 {@link #recall} 换成"向量召回 + 词法召回"混合即可，
 * 后面的重排（{@link FindAgent}）不用改。
 */
@Service
public class LibraryRetriever {

    /** TMDB 类型 id → 中文名，只收录常用的，够模型理解就行 */
    private static final Map<Integer, String> GENRES = Map.ofEntries(
            Map.entry(28, "动作"), Map.entry(12, "冒险"), Map.entry(16, "动画"),
            Map.entry(35, "喜剧"), Map.entry(80, "犯罪"), Map.entry(99, "纪录"),
            Map.entry(18, "剧情"), Map.entry(10751, "家庭"), Map.entry(14, "奇幻"),
            Map.entry(36, "历史"), Map.entry(27, "恐怖"), Map.entry(10402, "音乐"),
            Map.entry(9648, "悬疑"), Map.entry(10749, "爱情"), Map.entry(878, "科幻"),
            Map.entry(53, "惊悚"), Map.entry(10752, "战争"), Map.entry(37, "西部"),
            Map.entry(10759, "动作冒险"), Map.entry(10765, "科幻奇幻"), Map.entry(10762, "儿童"),
            Map.entry(10763, "新闻"), Map.entry(10764, "真人秀"), Map.entry(10766, "肥皂剧"),
            Map.entry(10767, "脱口秀"), Map.entry(10768, "战争政治"));

    private final MediaItemRepository items;
    private final MediaFileRepository files;

    public LibraryRetriever(MediaItemRepository items, MediaFileRepository files) {
        this.items = items;
        this.files = files;
    }

    public record Candidate(long id, String title, Integer year, String type, Double rating,
                            List<String> genres, String overview, String posterUrl,
                            long fileCount) {
    }

    /** 全库快照（片库一般几百条，直接内存算，省得引一个索引库） */
    public List<Candidate> all() {
        List<Candidate> out = new ArrayList<>();
        for (MediaItem item : items.findAll()) {
            long count = files.countByMediaItemId(item.getId());
            if (count == 0) {
                continue;
            }
            out.add(new Candidate(
                    item.getId(),
                    item.getTitle(),
                    item.getReleaseYear(),
                    item.getType() == null ? "SHOW" : item.getType().name(),
                    item.getRating(),
                    genreNames(item.getGenreIds()),
                    shorten(item.getOverview(), 90),
                    item.getPosterFile() == null ? null : "/posters/" + item.getPosterFile(),
                    count));
        }
        return out;
    }

    /** 召回 top-N：关键词命中 + 类型匹配 + 年代接近 + 评分加权 */
    public List<Candidate> recall(String query, int limit) {
        List<Candidate> all = all();
        if (all.isEmpty()) {
            return List.of();
        }
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return all.stream()
                    .sorted(Comparator.comparing((Candidate c) -> c.rating() == null ? 0 : c.rating()).reversed())
                    .limit(limit)
                    .toList();
        }

        // 1) 提取约束
        Set<String> genreHits = new LinkedHashSet<>();
        for (Map.Entry<Integer, String> e : GENRES.entrySet()) {
            if (q.contains(e.getValue())) {
                genreHits.add(e.getValue());
            }
        }
        Integer minRating = extractMinRating(q);
        int yearFrom = 0;
        int yearTo = 0;
        java.util.regex.Matcher years = java.util.regex.Pattern.compile("(19|20)\\d{2}").matcher(q);
        List<Integer> foundYears = new ArrayList<>();
        while (years.find()) {
            foundYears.add(Integer.parseInt(years.group()));
        }
        if (foundYears.size() >= 2) {
            yearFrom = Math.min(foundYears.get(0), foundYears.get(1));
            yearTo = Math.max(foundYears.get(0), foundYears.get(1));
        }

        // 2) "像《某某》" —— 找到参考片，用它的类型/年代做扩展
        String referenceTitle = extractQuotedTitle(q);
        Candidate reference = null;
        if (referenceTitle != null) {
            reference = all.stream()
                    .filter(c -> c.title() != null && c.title().contains(referenceTitle))
                    .findFirst().orElse(null);
            if (reference != null) {
                for (String g : reference.genres()) {
                    genreHits.add(g);
                }
            }
        }

        // 3) 关键词（去掉类型词、年份、虚词）
        List<String> keywords = keywords(q, genreHits);

        List<Scored> scored = new ArrayList<>();
        for (Candidate c : all) {
            if (reference != null && c.id() == reference.id()) {
                continue;
            }
            if (minRating != null && (c.rating() == null || c.rating() < minRating)) {
                continue;
            }
            if (yearFrom > 0 && (c.year() == null || c.year() < yearFrom || c.year() > yearTo)) {
                continue;
            }
            double score = 0;
            String title = c.title() == null ? "" : c.title();
            String overview = c.overview() == null ? "" : c.overview();
            for (String k : keywords) {
                if (title.contains(k)) {
                    score += 3;
                } else if (overview.contains(k)) {
                    score += 1;
                }
            }
            for (String g : genreHits) {
                if (c.genres().contains(g)) {
                    score += 2;
                }
            }
            if (reference != null && c.year() != null && reference.year() != null) {
                int gap = Math.abs(c.year() - reference.year());
                score += Math.max(0, 1.5 - gap * 0.15);
            }
            if (c.rating() != null) {
                score += c.rating() * 0.15;
            }
            // 完全没命中任何条件时保留一个很小的基础分，让"随便推荐"也有结果
            if (score <= 0 && (keywords.isEmpty() || genreHits.isEmpty())) {
                score = 0.1;
            }
            if (score > 0) {
                scored.add(new Scored(c, score));
            }
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        return scored.stream().limit(limit).map(Scored::candidate).toList();
    }

    private record Scored(Candidate candidate, double score) {
    }

    private static List<String> keywords(String q, Set<String> genreHits) {
        String cleaned = q;
        for (String g : genreHits) {
            cleaned = cleaned.replace(g, " ");
        }
        cleaned = cleaned.replaceAll("(19|20)\\d{2}", " ")
                .replaceAll("[《》\"'「」『』，。！？、,.!?：:；;（）()\\[\\]]", " ")
                .replaceAll("(?i)推荐|找一?部|有没有|想看|类似|像|的|那种|一部|电影|剧集|片子|好看|评分|以上|分", " ");
        List<String> out = new ArrayList<>();
        for (String token : cleaned.split("\\s+")) {
            String t = token.trim();
            if (t.length() >= 2 && !out.contains(t)) {
                out.add(t);
            }
        }
        return out;
    }

    private static Integer extractMinRating(String q) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("([6-9](?:\\.\\d)?)\\s*分?以上|评分\\s*([6-9](?:\\.\\d)?)").matcher(q);
        if (m.find()) {
            String v = m.group(1) != null ? m.group(1) : m.group(2);
            return (int) Math.ceil(Double.parseDouble(v));
        }
        return null;
    }

    private static String extractQuotedTitle(String q) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[《「\"]([^》」\"]{1,30})[》」\"]").matcher(q);
        return m.find() ? m.group(1).trim() : null;
    }

    private static List<String> genreNames(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : csv.split(",")) {
            try {
                String name = GENRES.get(Integer.parseInt(part.trim()));
                if (name != null) {
                    out.add(name);
                }
            } catch (NumberFormatException ignored) {
                // 脏数据忽略
            }
        }
        return out;
    }

    private static String shorten(String text, int limit) {
        if (text == null) {
            return "";
        }
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= limit ? clean : clean.substring(0, limit) + "…";
    }
}
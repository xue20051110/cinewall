package com.cinewall.scan;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * 标题归一化 + 候选扩写。
 *
 * <p>真实网盘里的片名经常被"防和谐"改烂：{@code 黑钱圣d}、{@code 瑞R和R蒂}、{@code G 国土安全}。
 * 直接拿原文搜 TMDB 命中率很低，所以这里生成若干候选 query 并行召回。
 *
 * <p>注意：不生成拼音候选——TMDB 不支持拼音检索，拼音只适合本地比对。
 */
public final class TitleNormalizer {

    private static final java.util.regex.Pattern QUALITY = java.util.regex.Pattern.compile(
            "(?i)(?<![a-z0-9])(2160p|1080p|720p|480p|4k|8k|hevc|h264|h265|x264|x265"
                    + "|hdr10\\+?|hdr|dolby|vision|remux|blu-?ray|web-?dl|webrip|hdtv"
                    + "|aac|ac3|eac3|ddp|dts(?:-hd)?|truehd|atmos|10bit|8bit|hd)(?![a-z0-9])");

    private TitleNormalizer() {
    }

    /** 去掉画质/编码标记；剥完太短（如 "24 HD" → "24"）就认为不可靠，返回原文 */
    static String stripQuality(String text) {
        String cleaned = QUALITY.matcher(text).replaceAll(" ").replaceAll("\\s+", " ").trim();
        return cleaned.length() >= 3 ? cleaned : text;
    }

    /**
     * 生成搜索候选，按优先级排列，最多 4 个。
     */
    public static List<String> queries(String rawTitle) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (rawTitle == null || rawTitle.isBlank()) {
            return List.of();
        }
        String base = rawTitle.trim();
        // 先剥离画质/编码词："大染坊.4K" → "大染坊"，避免 "4K" 这种短词在 TMDB 上撞出一堆风景片
        add(out, stripQuality(base));
        add(out, base);

        // 1) 去掉夹在中文里的单个字母/数字：黑钱圣d → 黑钱圣，瑞R和R蒂 → 瑞和蒂
        add(out, stripInterleaved(base));

        // 2) 去掉空格：地狱乐 S1 已经处理过，这里处理 "女 儿 的 家"
        add(out, base.replaceAll("\\s+", ""));

        // 3) 中英混排时，分别取纯中文 / 纯英文
        String cjk = base.replaceAll("[^\\p{IsHan}]+", " ").trim();
        String latin = base.replaceAll("[\\p{IsHan}]+", " ").trim();
        add(out, cjk);
        add(out, latin);

        // 4) 去掉季范围 / 开头的单字母："降世神通S1-S3 三季" → "降世神通"，"G 国土安全 全8季" → "国土安全"
        add(out, stripSeason(stripLeadingLetter(base)));

        List<String> result = new ArrayList<>(out);
        return result.size() > 5 ? result.subList(0, 5) : result;
    }

    /** 去掉 S1-S3 / 全8季 / 三季 / 第2季 这类季标记 */
    static String stripSeason(String text) {
        String r = text;
        r = r.replaceAll("(?i)\\bs?\\d{1,2}\\s*[-~]\\s*s?\\d{1,2}\\b", " ");
        r = r.replaceAll("(?i)\\bs\\d{1,2}\\b", " ");
        r = r.replaceAll("全\\s*\\d+\\s*季", " ");
        r = r.replaceAll("第\\s*[0-9一二三四五六七八九十]+\\s*季", " ");
        r = r.replaceAll("[0-9一二三四五六七八九十]+\\s*季", " ");
        return r.replaceAll("\\s+", " ").trim();
    }

    /** "G 国土安全" → "国土安全"；只处理"单字母 + 空格 + 中文"这种 */
    static String stripLeadingLetter(String text) {
        return text.replaceAll("^[A-Za-z]\\s+(?=\\p{IsHan})", "").trim();
    }

    private static void add(LinkedHashSet<String> out, String value) {
        if (value == null) {
            return;
        }
        String v = value.trim().replaceAll("\\s+", " ");
        if (v.length() < 2) {
            return;
        }
        // 单纯的质量标记（"S1"、"1080P"）不要当搜索词
        String lower = v.toLowerCase(Locale.ROOT);
        if (lower.matches("^(s\\d{1,2}|e\\d{1,3}|\\d{3,4}p|4k|8k)$")) {
            return;
        }
        out.add(v);
    }

    /**
     * 去掉夹在汉字之间的单个 ASCII 字母/数字，以及汉字结尾处的单个字母。
     */
    static String stripInterleaved(String text) {
        String result = text.replaceAll("(?<=\\p{IsHan})[A-Za-z0-9](?=\\p{IsHan})", "");
        result = result.replaceAll("(?<=\\p{IsHan})[A-Za-z0-9]+$", "");
        return result.replaceAll("\\s+", " ").trim();
    }
}
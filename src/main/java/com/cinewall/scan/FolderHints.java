package com.cinewall.scan;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 从路径里找"参考信息"。
 *
 * <p>真实网盘里经常出现这种结构：
 * <pre>
 *   幕府将军/Season 02/S02E05.mkv
 * </pre>
 * 文件名本身只有季集号，剧名在父目录上，所以解析时需要往上找一层。
 */
public final class FolderHints {

    /** 纯季/集/花絮这类目录名，不能当片名用 */
    private static final Pattern SEASON_LIKE = Pattern.compile(
            "(?i)^(season[ ._-]?\\d{1,2}|s\\d{1,2}|specials?|extras?|featurettes?"
                    + "|第\\s*.{1,3}\\s*季|正片|花絮|特典|cd\\d|disc\\d|\\d{1,3})$");

    /** 通用目录名，同样不能当片名 */
    private static final Pattern GENERIC = Pattern.compile(
            "(?i)^(video|videos|movie|movies|film|films|download|downloads|new folder"
                    + "|新建文件夹|未命名|临时|temp|tmp|我的备份|备份|文件还原|夸克云解压)$");

    /** 目录名里出现这些，说明它是"资源描述"而不是片名 */
    private static final Pattern JUNK = Pattern.compile(
            "(?i)(\\d{3,4}p|\\b4k\\b|\\b8k\\b|remux|blu-?ray|web-?dl|webrip|hdtv|hdr|sdr"
                    + "|ddp|amzn|nf|dsnp|内封|内嵌|外挂|字幕|简英|简中|双语|特效|原盘|高码"
                    + "|重制|修复|合集|全集|第.{1,3}季|season|disc\\d|cd\\d"
                    + "|全\\s*\\d+\\s*集|\\d+\\s*集全|更新至\\s*\\d+|完结|\\d+(\\.\\d+)?\\s*[gG]\\b)");

    private static final Pattern BRACKETS = Pattern.compile("\\[[^\\]]*]|【[^】]*】|\\([^)]*\\)|（[^）]*）|\\{[^}]*}");

    private FolderHints() {
    }

    /**
     * 往上找最多 3 层，返回第一个"像片名"的目录名；找不到返回 null。
     */
    public static String showHint(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return null;
        }
        String[] parts = filePath.replace('\\', '/').split("/");
        // parts[length-1] 是文件名，从它上面一层开始，最多往上找 6 层
        for (int i = parts.length - 2; i >= 0 && i >= parts.length - 7; i--) {
            String raw = parts[i].trim();
            if (raw.isEmpty() || raw.contains(":")) {
                continue;
            }
            String stripped = stripQuality(raw);
            if (stripped.length() < 2) {
                continue;
            }
            if (SEASON_LIKE.matcher(stripped).matches() || GENERIC.matcher(stripped).matches()) {
                continue;
            }
            String cleaned = clean(stripped);
            if (!cleaned.isBlank() && !isJunkCandidate(cleaned)) {
                // 目录名本身也可能带集号（"Jigokuraku - 13 (BD"），再解析一遍把集号剥掉
                String title = FileNameParser.parse(cleaned).title();
                if (!title.isBlank() && !"未知影片".equals(title)) {
                    return title;
                }
                return cleaned;
            }
        }
        return null;
    }

    /**
     * 把路径上所有"像片名"的目录按由近到远返回（最多 4 个）。
     *
     * <p>真实习惯是把资源存成 {@code 已看/盗火线/D 盗G线 (1995)/...}，
     * 片名可能在任意一层，所以不能只取最近的一层。
     */
    public static java.util.List<String> candidates(String filePath) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (filePath == null || filePath.isBlank()) {
            return out;
        }
        String[] parts = filePath.replace('\\', '/').split("/");
        for (int i = parts.length - 2; i >= 0 && i >= parts.length - 7; i--) {
            String raw = parts[i].trim();
            if (raw.isEmpty() || raw.contains(":")) {
                continue;
            }
            // 目录名可能带质量标记（"大染坊.4K"），剥掉后剩下的才是片名；
            // 只有在剥完什么都不剩时，才认为这层目录没有信息。
            String stripped = stripQuality(raw);
            if (stripped.length() < 2) {
                continue;
            }
            if (SEASON_LIKE.matcher(stripped).matches() || GENERIC.matcher(stripped).matches()) {
                continue;
            }
            String cleaned = clean(stripped);
            if (cleaned.isBlank() || isJunkCandidate(cleaned)) {
                continue;
            }
            String title = FileNameParser.parse(cleaned).title();
            String value = (!title.isBlank() && !"未知影片".equals(title)) ? title : cleaned;
            if (!out.contains(value)) {
                out.add(value);
            }
            if (out.size() >= 4) {
                break;
            }
        }
        // 短的更像片名（"辐射" 比 "F 辐射 附第1季" 更像），排前面能提高搜中率。
        // 稳定排序：等长的保持"由近到远"的原有顺序。
        out.sort(java.util.Comparator.comparingInt(String::length));
        return out;
    }

    /** 去掉目录名里的质量标记（4K/1080p/REMUX/内封字幕…），保留片名部分 */
    private static String stripQuality(String raw) {
        String s = JUNK.matcher(raw).replaceAll(" ");
        return s.replaceAll("\\s+", " ").trim();
    }

    /** 去掉画质词后什么都不剩的名字，不该拿去搜 TMDB（"S01 +"、"1080P"、"1" 这种） */
    private static boolean isJunkCandidate(String cleaned) {
        String t = cleaned.trim();
        if (t.length() < 2) {
            return true;
        }
        // 季号残留：S01 / S01 + / S1- / 第2季
        if (t.matches("(?i)^s\\d{1,2}\\s*[+\\-·]*$")) {
            return true;
        }
        if (t.matches("^第\\s*[0-9一二三四五六七八九十]{1,2}\\s*季$")) {
            return true;
        }
        // 去掉标点后只剩一个字符，也没有检索价值
        return t.replaceAll("[^\\p{IsHan}A-Za-z0-9]", "").length() < 2;
    }

    /**
     * 从目录名推断季号。
     *
     * <p>很多资源按季建目录：{@code 国土安全/S01/01.mkv}——文件名里只有集号，
     * 季号写在上一层目录。不补的话所有季的"01.mkv"会被当成同一集。
     */
    public static Integer seasonFromPath(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        String[] parts = path.replace('\\', '/').split("/");
        // 从最近的目录往上找 3 层就够了（S01 / 第2季 / Season 3）
        for (int i = parts.length - 2; i >= 0 && i >= parts.length - 4; i--) {
            Integer season = seasonFromSegment(parts[i]);
            if (season != null) {
                return season;
            }
        }
        return null;
    }

    private static Integer seasonFromSegment(String raw) {
        String t = raw == null ? "" : raw.trim();
        if (t.isEmpty()) {
            return null;
        }
        java.util.regex.Matcher m = Pattern.compile("(?i)^s(\\d{1,2})(?![0-9])").matcher(t);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        m = Pattern.compile("(?i)^season\\s*[._-]?\\s*(\\d{1,2})(?![0-9])").matcher(t);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        m = Pattern.compile("^第\\s*(\\d{1,2}|[一二三四五六七八九十]{1,3})\\s*季").matcher(t);
        if (m.find()) {
            return FileNameParser.toNumber(m.group(1));
        }
        return null;
    }

    /** 去掉目录名里的方括号内容和多余标点 */
    private static String clean(String raw) {
        String text = BRACKETS.matcher(raw).replaceAll(" ");
        text = text.replace('_', ' ').replace('.', ' ');
        text = text.replaceAll("\\s+", " ").trim();
        text = text.replaceAll("^[-–—:：·,，.]+", "").replaceAll("[-–—:：·,，.]+$", "").trim();
        return text;
    }

    /**
     * 判断解析出来的标题是不是"不完整"，需要拿目录名补。
     */
    public static boolean isWeakTitle(String title) {
        if (title == null || title.isBlank() || "未知影片".equals(title)) {
            return true;
        }
        String t = title.trim().toLowerCase(Locale.ROOT);
        if (t.length() <= 1) {
            return true;
        }
        // 只有季集号：S02E05 / E05 / S02 / 05 / 36完 / 12集
        return t.matches("^s\\d{1,2}(e\\d{1,3})?$")
                || t.matches("^e\\d{1,3}$")
                || t.matches("^ep?\\d{1,3}$")
                || t.matches("^\\d{1,4}$")
                || t.matches("^第?\\s*\\d{1,4}\\s*(完|集|话|話|回|end|final)?$");
    }
}
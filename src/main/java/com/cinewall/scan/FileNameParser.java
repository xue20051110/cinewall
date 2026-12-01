package com.cinewall.scan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 规则版文件名解析器。
 *
 * <p>目标是把这类名字：
 * {@code [诸神字幕组]流浪地球2.2023.2160p.HDR.国语中字.mkv}
 * 解析成 {@code title=流浪地球2, year=2023}。
 *
 * <p>做不到 100%，剩下的 20% 交给两件事：前端手动纠正 + M2 的 LLM 兜底。
 */
public final class FileNameParser {

    private static final Pattern YEAR = Pattern.compile("(?<!\\d)(19\\d{2}|20[0-3]\\d)(?!\\d)");
    private static final Pattern SXXEXX = Pattern.compile("(?i)s(\\d{1,2})\\s*[._\\- ]?\\s*e(\\d{1,4})");
    private static final Pattern CN_SEASON = Pattern.compile("第\\s*([0-9一二三四五六七八九十]+)\\s*季");
    private static final Pattern CN_EPISODE = Pattern.compile("第\\s*([0-9一二三四五六七八九十]+)\\s*[集话話]");
    private static final Pattern EP_ONLY =
            Pattern.compile("(?i)(?:^|[\\s._\\-\\[\\]])(?:ep|e)(\\d{1,4})(?=[\\s._\\-\\[\\]]|$)");
    /** "Jigokuraku - 13" / "Jigokuraku - 13 (BD" 这种结尾的集号 */
    private static final Pattern DASH_EP =
            Pattern.compile("\\s+-\\s+(\\d{1,4})(?:-(\\d{1,4}))?(?=[\\s\\[\\](),._-]|$)");
    /** "地狱乐 #13" 这种 */
    private static final Pattern HASH_EP = Pattern.compile("#\\s*(\\d{1,4})(?=[\\s\\[\\](),._-]|$)");
    /** "01 HD.mkv" / "02.mkv" 这种以集号开头的 */
    private static final Pattern START_EP = Pattern.compile("^(\\d{1,3})(?=[\\s._\\-\\[\\]()]|$)");
    /**
     * "19、借物少女艾莉缇2010" / "117.借东西的小人" —— 开头数字是收藏列表编号。
     *
     * <p>只有数字后面紧跟**中文**时才算编号：{@code 100.Meters.2025} 里的 100 是片名的一部分
     * （"100 Meters"），删掉就搜不到正确条目了。
     */
    private static final Pattern LIST_PREFIX = Pattern.compile("^\\d{1,4}\\s*[、．。，,.：:）)]\\s*(?=\\p{IsHan})");
    /** 整个文件名就是"36完"/"12集"/"第8话"：集号 + 完结标记，没有片名 */
    private static final Pattern BARE_EP_SUFFIX = Pattern.compile("^第?\\s*(\\d{1,3})\\s*(完|集|话|話)$");
    /** 标题末尾的季标记：S01 / S1 / 第一季 */
    private static final Pattern TRAILING_SEASON =
            Pattern.compile("(?i)\\s*(s\\d{1,2}|第\\s*[0-9一二三四五六七八九十]+\\s*季)$");
    /** "EP18-21" / "EP05" 这种 */
    private static final Pattern EP_RANGE =
            Pattern.compile("(?i)(?:^|[\\s._\\-\\[])ep?(\\d{1,3})(?:-(\\d{1,3}))?(?=[\\s._\\-\\]]|$)");
    private static final Pattern BRACKETS = Pattern.compile("\\[[^\\]]*]|【[^】]*】|\\([^)]*\\)|（[^）]*）|\\{[^}]*}");

    private static final Pattern TAG_WORDS = Pattern.compile(
            "(?i)(?<![a-z0-9])(2160p|1080p|720p|480p|4k|8k|bluray|blu-ray|bdrip|web-?dl|webrip|hdtv|remux"
                    + "|hdr10\\+|hdr10|hdr|dolby|vision|dv|x264|x265|h\\.?264|h\\.?265|hevc|avc|aac|ac3|eac3"
                    + "|dts(?:-hd)?|truehd|atmos|10bit|8bit|60fps|50fps|chs|cht|eng|gb|big5|proper|repack"
                    + "|extended|imax|uhd|fullhd|vostfr|multi|remux)(?![a-z0-9])");

    private static final String[] CN_TAGS = {
            "中文字幕", "中文", "中字", "国语", "粤语", "双语", "中英", "字幕", "内封", "外挂", "内嵌",
            "无删减", "完整版", "导演剪辑版", "加长版", "蓝光", "原盘", "高清", "超清", "修复版", "重制版",
            "合集", "全集", "完结", "更新至", "抢先版", "枪版", "清晰版", "正式版"
    };

    private FileNameParser() {
    }

    public static ParsedName parse(String rawFileName) {
        if (rawFileName == null || rawFileName.isBlank()) {
            return new ParsedName("未知影片", null, null, null);
        }
        String name = stripExtension(rawFileName);
        // 去掉开头的收藏编号（"19、xxx" / "117.xxx"），否则会被当成片名去搜
        name = LIST_PREFIX.matcher(name).replaceFirst("");
        String work = name.replace('_', ' ').replace('.', ' ')
                .replace('【', '[').replace('】', ']')
                .replace('（', '(').replace('）', ')');

        Integer season = null;
        Integer episode = null;
        boolean markerAtStart = false;
        Matcher sxxexx = SXXEXX.matcher(work);
        if (sxxexx.find()) {
            season = Integer.parseInt(sxxexx.group(1));
            episode = Integer.parseInt(sxxexx.group(2));
            // 文件名以季集号开头（S09E10 AMZN DDP5 1.mkv），说明片名不在文件名里
            markerAtStart = sxxexx.start() == 0;
        } else {
            Matcher cnSeason = CN_SEASON.matcher(work);
            if (cnSeason.find()) {
                season = toNumber(cnSeason.group(1));
            }
            Matcher cnEpisode = CN_EPISODE.matcher(work);
            if (cnEpisode.find()) {
                episode = toNumber(cnEpisode.group(1));
            }
            if (episode == null) {
                Matcher ep = EP_ONLY.matcher(work);
                if (ep.find()) {
                    episode = Integer.parseInt(ep.group(1));
                }
            }
            if (episode == null) {
                Matcher dash = DASH_EP.matcher(work);
                if (dash.find()) {
                    episode = Integer.parseInt(dash.group(1));
                    markerAtStart = dash.start() == 0;
                }
            }
            if (episode == null) {
                Matcher range = EP_RANGE.matcher(work);
                if (range.find()) {
                    episode = Integer.parseInt(range.group(1));
                    markerAtStart = range.start() == 0;
                }
            }
            if (episode == null) {
                Matcher hash = HASH_EP.matcher(work);
                if (hash.find()) {
                    episode = Integer.parseInt(hash.group(1));
                }
            }
            if (episode == null) {
                Matcher bare = BARE_EP_SUFFIX.matcher(work.trim());
                if (bare.find()) {
                    episode = Integer.parseInt(bare.group(1));
                    markerAtStart = true;
                }
            }
            if (episode == null) {
                Matcher start = START_EP.matcher(work);
                // 只在"数字后面全是标签"时才算集号，避免把《12 Angry Men》《12怒汉》当成第 12 集
                if (start.find()) {
                    String rest = work.substring(start.end());
                    for (String tag : CN_TAGS) {
                        rest = rest.replace(tag, " ");
                    }
                    rest = BRACKETS.matcher(rest).replaceAll(" ");
                    if (!rest.matches(".*[a-z\\p{IsHan}].*")) {
                        episode = Integer.parseInt(start.group(1));
                        markerAtStart = true;
                    }
                }
            }
        }

        // 年份 = 标题之后出现的第一个年份（标题里可能本身带年份，比如《1917》《2012》）
        Integer year = null;
        int cut = work.length();
        Matcher yearMatcher = YEAR.matcher(work);
        while (yearMatcher.find()) {
            if (yearMatcher.start() > 0) {
                year = Integer.parseInt(yearMatcher.group(1));
                cut = yearMatcher.start();
                break;
            }
        }

        // 标题 = 第一个"年份/季集标记"之前的部分
        Matcher cutSxxExx = SXXEXX.matcher(work);
        if (cutSxxExx.find()) {
            cut = Math.min(cut, cutSxxExx.start());
        }
        Matcher cutCnSeason = CN_SEASON.matcher(work);
        if (cutCnSeason.find()) {
            cut = Math.min(cut, cutCnSeason.start());
        }
        Matcher cutCnEpisode = CN_EPISODE.matcher(work);
        if (cutCnEpisode.find()) {
            cut = Math.min(cut, cutCnEpisode.start());
        }
        Matcher cutDash = DASH_EP.matcher(work);
        if (cutDash.find()) {
            cut = Math.min(cut, cutDash.start());
        }
        Matcher cutRange = EP_RANGE.matcher(work);
        if (cutRange.find()) {
            cut = Math.min(cut, cutRange.start());
        }
        Matcher cutHash = HASH_EP.matcher(work);
        if (cutHash.find()) {
            cut = Math.min(cut, cutHash.start());
        }
        if (cut <= 0) {
            cut = work.length();
        }

        String title = work.substring(0, cut);
        title = BRACKETS.matcher(title).replaceAll(" ");
        title = TAG_WORDS.matcher(title).replaceAll(" ");
        for (String tag : CN_TAGS) {
            title = title.replace(tag, " ");
        }
        title = title.replaceAll("\\s+", " ").trim();
        title = TRAILING_SEASON.matcher(title).replaceAll(" ");
        title = title.replaceAll("^[-–—:：·,，.]+", "").replaceAll("[-–—:：·,，.]+$", "").trim();

        if (markerAtStart) {
            title = "";
        }

        if (title.isBlank()) {
            title = "未知影片";
        }
        return new ParsedName(title, year, season, episode);
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static Integer toNumber(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        if (raw.matches("\\d+")) {
            return Integer.parseInt(raw);
        }
        int value = 0;
        for (char c : raw.toCharArray()) {
            int digit = "零一二三四五六七八九".indexOf(c);
            if (digit >= 0) {
                value = value * 10 + digit;
            } else if (c == '十') {
                value = value == 0 ? 10 : value * 10;
            }
        }
        return value == 0 ? null : value;
    }
}
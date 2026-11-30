package com.cinewall.scan;

import com.cinewall.config.AppProperties;
import com.cinewall.storage.RemoteFile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 判断一个视频文件"像不像影视作品"。
 *
 * <p>真实网盘根目录里混着网课、教程、备份、录屏，直接全扫会把影视墙变成杂物墙。
 * 这里用一组便宜但有效的信号打分：
 * <ul>
 *   <li>体积：正片通常几百 MB 起，网课往往几十 MB</li>
 *   <li>命名：年份、分辨率、编码、SxxExx、中字/蓝光 等</li>
 *   <li>路径：命中"我的备份 / 文件还原 / 课程"这类目录直接否决</li>
 * </ul>
 *
 * <p>分数 ≥ 阈值才收。阈值可在 application.yml 调。
 */
@Component
public class ContentGate {

    private static final Pattern YEAR = Pattern.compile("(?<!\\d)(19\\d{2}|20[0-3]\\d)(?!\\d)");
    private static final Pattern QUALITY = Pattern.compile(
            "(?i)(2160p|1080p|720p|4k|bluray|blu-ray|web-?dl|webrip|hdtv|remux|hdr|x264|x265|hevc)");
    private static final Pattern EPISODE = Pattern.compile("(?i)(s\\d{1,2}[ ._-]?e\\d{1,3}|第\\s*\\d+\\s*[集话話])");
    /** "01 HD.mkv" / "02.mkv"：纯集号文件名，在剧集目录里很常见，不该被当成杂物 */
    private static final Pattern BARE_EPISODE = Pattern.compile("^\\d{1,3}(?=[\\s._\\-\\[\\]()]|$)");
    private static final Pattern MOVIE_WORDS = Pattern.compile(
            "(?i)(电影|剧场版|蓝光|原盘|中字|中英|双语|字幕组|complete|season)");

    private final AppProperties.Filter cfg;

    public ContentGate(AppProperties props) {
        this.cfg = props.filter();
    }

    public boolean enabled() {
        return cfg != null && cfg.enabled();
    }

    public boolean accept(RemoteFile file) {
        return score(file) >= cfg.minScore();
    }

    /**
     * 打分。分数越高越像影视；负数表示明显不是。
     */
    public int score(RemoteFile file) {
        String path = file.path().replace('\\', '/');
        String name = file.name() == null ? "" : file.name();
        String lowerPath = path.toLowerCase(Locale.ROOT);

        if (hitsAny(lowerPath, cfg.excludeDirs())) {
            return -100;
        }

        int score = 0;

        long mb = file.size() / 1024 / 1024;
        if (mb >= 1500) {
            score += 3;
        } else if (mb >= 600) {
            score += 2;
        } else if (mb >= 250) {
            score += 1;
        } else if (mb < 80) {
            score -= 3;
        }

        if (YEAR.matcher(name).find()) {
            score += 2;
        }
        if (QUALITY.matcher(name).find()) {
            score += 2;
        }
        if (EPISODE.matcher(name).find() || EPISODE.matcher(path).find()) {
            score += 2;
        }
        if (BARE_EPISODE.matcher(name).find()) {
            score += 2;
        }
        if (MOVIE_WORDS.matcher(name).find()) {
            score += 1;
        }
        if (hitsAny(lowerPath, cfg.excludeKeywords())) {
            score -= 4;
        }

        return score;
    }

    private static boolean hitsAny(String text, List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) {
            return false;
        }
        for (String keyword : keywords) {
            if (keyword == null || keyword.isBlank()) {
                continue;
            }
            if (text.contains(keyword.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
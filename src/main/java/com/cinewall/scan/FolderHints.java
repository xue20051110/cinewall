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
                    + "|第\\s*.{1,3}\\s*季|正片|花絮|特典|cd\\d|disc\\d)$");

    /** 通用目录名，同样不能当片名 */
    private static final Pattern GENERIC = Pattern.compile(
            "(?i)^(video|videos|movie|movies|film|films|download|downloads|new folder"
                    + "|新建文件夹|未命名|临时|temp|tmp|我的备份|备份|文件还原|夸克云解压)$");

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
        // parts[length-1] 是文件名，从它上面一层开始
        for (int i = parts.length - 2; i >= 0 && i >= parts.length - 4; i--) {
            String name = parts[i].trim();
            if (name.isEmpty() || name.contains(":")) {
                continue;
            }
            if (SEASON_LIKE.matcher(name).matches() || GENERIC.matcher(name).matches()) {
                continue;
            }
            return name;
        }
        return null;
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
        // 只有季集号：S02E05 / E05 / S02 / 05
        return t.matches("^s\\d{1,2}(e\\d{1,3})?$")
                || t.matches("^e\\d{1,3}$")
                || t.matches("^ep?\\d{1,3}$")
                || t.matches("^\\d{1,3}$");
    }
}
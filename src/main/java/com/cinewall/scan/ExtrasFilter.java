package com.cinewall.scan;

import java.util.regex.Pattern;

/**
 * 花絮 / 特典 / 片头片尾这类"非正片"视频的识别。
 *
 * <p>它们出现在网盘里很正常（字幕组顺手放的 NCOP/NCED、BD 附带的特典映像），
 * 但不该算作"没识别出来的影片"——否则未匹配角标永远是虚高的。
 */
public final class ExtrasFilter {

    private ExtrasFilter() {
    }

    /** 英文缩写，要求前后不是字母数字，避免误伤 "Spider" 里的 pv 之类 */
    private static final Pattern TOKEN = Pattern.compile(
            "(?i)(?<![a-z0-9])(ncop|nced|nced|ova|oad|pv|cm|menu|trailer|preview|sample|bonus|extra)(?![a-z0-9])");

    /** 中文 / 日文常见说法 */
    private static final Pattern CJK = Pattern.compile(
            "ノンクレジット|ノンテロップ|特典|花絮|预告片|映像特典|片头曲|片尾曲|制作特辑|拍摄花絮|采访|未公开");

    /**
     * @param fileName 文件名（含扩展名）
     * @param path     完整路径，用于判断是否位于"特典"目录下
     */
    public static boolean isExtra(String fileName, String path) {
        if (fileName == null) {
            return false;
        }
        String name = fileName;
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
        if (TOKEN.matcher(name).find() || CJK.matcher(name).find()) {
            return true;
        }
        // 上一层目录叫「特典」「花絮」「SPs」时，里面的视频也算花絮
        if (path != null) {
            String parent = path.replace('\\', '/');
            int slash = parent.lastIndexOf('/');
            if (slash > 0) {
                parent = parent.substring(0, slash);
                int slash2 = parent.lastIndexOf('/');
                String folder = slash2 >= 0 ? parent.substring(slash2 + 1) : parent;
                if (CJK.matcher(folder).find()) {
                    return true;
                }
            }
        }
        return false;
    }
}
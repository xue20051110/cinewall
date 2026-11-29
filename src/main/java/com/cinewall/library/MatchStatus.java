package com.cinewall.library;

public enum MatchStatus {
    /** 高置信度匹配到元数据源 */
    MATCHED,
    /** 低置信度，建议人工确认 */
    GUESSED,
    /** 完全没匹配上，用文件名兜底展示 */
    UNMATCHED
}
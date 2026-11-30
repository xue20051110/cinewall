package com.cinewall.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FilterSkipTest {

    /** 即使配置里什么都不写，内置黑名单也要生效 */
    private final AppProperties.Filter empty = new AppProperties.Filter(true, 3, List.of(), List.of());

    @Test
    void alwaysSkipsBackupFolders() {
        assertTrue(empty.skips("我的备份"));
        assertTrue(empty.skips("文件还原"));
        assertTrue(empty.skips("Backup"));
        assertTrue(empty.skips("xwechat_files"));
        assertTrue(empty.skips("WeChat Files"));
        assertTrue(empty.skips("$RECYCLE.BIN"));
        assertTrue(empty.skips("System Volume Information"));
    }

    @Test
    void keepsNormalFolders() {
        assertFalse(empty.skips("幕府将军"));
        assertFalse(empty.skips("恐怖游轮"));
        assertFalse(empty.skips("来自：分享"));
    }

    @Test
    void customExcludeDirsAlsoWork() {
        AppProperties.Filter custom = new AppProperties.Filter(true, 3, List.of("我的电影"), List.of());
        assertTrue(custom.skips("我的电影"));
        assertFalse(custom.skips("幕府将军"));
    }

    @Test
    void skipsAnySegment() {
        assertTrue(empty.skipsAnySegment("/夸克/我的备份/xwechat_files/a/b/c.mp4"));
        assertFalse(empty.skipsAnySegment("/夸克/幕府将军/S02E05.mkv"));
    }
}
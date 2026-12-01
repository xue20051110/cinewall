package com.cinewall.scan;

import com.cinewall.config.AppProperties;
import com.cinewall.storage.RemoteFile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContentGateTest {

    private final ContentGate gate = new ContentGate(props());

    @Test
    void keepsRealMovie() {
        assertTrue(gate.accept(file("/夸克/恐怖游轮/Triangle.2009.BluRay.1080p.x265.mkv", 2_000_000_000L)));
    }

    @Test
    void keepsEpisodeWithoutTitleInName() {
        assertTrue(gate.accept(file("/夸克/幕府将军/S02E05.mkv", 1_200_000_000L)));
    }

    @Test
    void dropsOnlineCourse() {
        assertFalse(gate.accept(file("/夸克/英语/04 核心语法04.mp4", 120_000_000L)));
    }

    @Test
    void dropsBackupFolderEvenIfLooksLikeMovie() {
        assertFalse(gate.accept(file("/夸克/我的备份/某电影.2009.1080p.mkv", 2_000_000_000L)));
    }

    @Test
    void dropsTinyClipWithoutSignals() {
        assertFalse(gate.accept(file("/夸克/杂项/clip1.mp4", 30_000_000L)));
    }

    private static RemoteFile file(String path, long size) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return new RemoteFile(path, name, size, 0);
    }

    private static AppProperties props() {
        return new AppProperties(
                "./sample-media", "./data", 0,
                List.of("mp4", "mkv"),
                new AppProperties.Tmdb("", "https://api.themoviedb.org/3",
                        "https://image.tmdb.org/t/p/w500", "https://image.tmdb.org/t/p/w780",
                        "zh-CN", "", 0),
                new AppProperties.Storage("local"),
                new AppProperties.Webdav("", "", ""),
                new AppProperties.Filter(true, 3,
                        List.of("我的备份", "文件还原", "夸克云解压"),
                        List.of("课程", "教程", "语法", "听力", "四级", "六级")),
                new AppProperties.Scan(""),
                new AppProperties.Player(false, "mpv", ""),
                new AppProperties.Ai(false, "api", "", "", "", 0));
    }
}

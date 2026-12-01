package com.cinewall.scan;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderHintsTest {

    @Test
    void takesShowNameFromParentFolder() {
        assertEquals("幕府将军",
                FolderHints.showHint("/夸克/幕府将军/Season 02/S02E05.mkv"));
    }

    @Test
    void skipsSeasonFolder() {
        assertEquals("黑钱圣地",
                FolderHints.showHint("D:\\media\\黑钱圣地\\S01\\E05.mkv"));
    }

    @Test
    void skipsGenericFolder() {
        assertEquals("恐怖游轮",
                FolderHints.showHint("/夸克/恐怖游轮/downloads/triangle.mkv"));
    }

    @Test
    void returnsNullWhenNothingUseful() {
        assertEquals(null, FolderHints.showHint("/S01/E05.mkv"));
    }

    @Test
    void candidatesWalkUpThePath() {
        var list = FolderHints.candidates(
                "/已看/瑞克and莫蒂/瑞克和莫蒂(2013)/【高清剧集网发布 ColorTV】/第1季/第1集.mkv");
        assertTrue(list.contains("瑞克和莫蒂"), list.toString());
    }

    @Test
    void candidatesSkipSeasonAndBackupFolders() {
        var list = FolderHints.candidates("/我的备份/盗火线/D 盗G线 (1995)/S01/E01.mkv");
        assertFalse(list.contains("我的备份"));
        assertTrue(list.contains("盗火线"), list.toString());
    }

    @Test
    void detectsWeakTitles() {
        assertTrue(FolderHints.isWeakTitle("S02E05"));
        assertTrue(FolderHints.isWeakTitle("E05"));
        assertTrue(FolderHints.isWeakTitle("05"));
        assertTrue(FolderHints.isWeakTitle("未知影片"));
        assertFalse(FolderHints.isWeakTitle("Triangle"));
        assertFalse(FolderHints.isWeakTitle("黑钱圣地"));
    }

    @Test
    void readsSeasonFromParentFolder() {
        assertEquals(2, FolderHints.seasonFromPath("/夸克/国土安全/S02/01.mkv"));
        assertEquals(3, FolderHints.seasonFromPath("/夸克/Show/Season 3/05.mkv"));
        assertEquals(4, FolderHints.seasonFromPath("/夸克/Show/第四季/05.mkv"));
        assertNull(FolderHints.seasonFromPath("/夸克/Show/05.mkv"));
    }
}
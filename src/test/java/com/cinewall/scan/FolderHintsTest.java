package com.cinewall.scan;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void detectsWeakTitles() {
        assertTrue(FolderHints.isWeakTitle("S02E05"));
        assertTrue(FolderHints.isWeakTitle("E05"));
        assertTrue(FolderHints.isWeakTitle("05"));
        assertTrue(FolderHints.isWeakTitle("未知影片"));
        assertFalse(FolderHints.isWeakTitle("Triangle"));
        assertFalse(FolderHints.isWeakTitle("黑钱圣地"));
    }
}
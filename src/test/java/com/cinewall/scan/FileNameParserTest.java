package com.cinewall.scan;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileNameParserTest {

    @Test
    void parsesChineseMovieWithFanSubTags() {
        ParsedName parsed = FileNameParser.parse("[诸神字幕组]流浪地球2.2023.2160p.HDR.国语中字.mkv");
        assertEquals("流浪地球2", parsed.title());
        assertEquals(2023, parsed.year());
        assertNull(parsed.season());
        assertTrue(!parsed.isEpisode());
    }

    @Test
    void parsesEnglishMovie() {
        ParsedName parsed = FileNameParser.parse("The.Matrix.1999.1080p.BluRay.x264.mkv");
        assertEquals("The Matrix", parsed.title());
        assertEquals(1999, parsed.year());
    }

    @Test
    void parsesSeasonEpisode() {
        ParsedName parsed = FileNameParser.parse("三体.S01E05.2160p.WEB-DL.mkv");
        assertEquals("三体", parsed.title());
        assertEquals(1, parsed.season());
        assertEquals(5, parsed.episode());
        assertTrue(parsed.isEpisode());
    }

    @Test
    void parsesChineseSeasonAndEpisode() {
        ParsedName parsed = FileNameParser.parse("漫长的季节.第1季.第03集.1080p.mp4");
        assertEquals("漫长的季节", parsed.title());
        assertEquals(1, parsed.season());
        assertEquals(3, parsed.episode());
    }

    @Test
    void keepsNumericTitleAndTakesTrailingYear() {
        ParsedName parsed = FileNameParser.parse("1917.2019.1080p.mkv");
        assertEquals("1917", parsed.title());
        assertEquals(2019, parsed.year());
    }

    @Test
    void fallsBackWhenNameIsGarbage() {
        ParsedName parsed = FileNameParser.parse("a.mkv");
        assertEquals("a", parsed.title());
    }

    @Test
    void parsesEpisodeWithTrailingBrackets() {
        ParsedName parsed = FileNameParser.parse("Jigokuraku - 13 (BD 1080p).mkv");
        assertEquals("Jigokuraku", parsed.title());
        assertEquals(13, parsed.episode());
    }

    @Test
    void parsesHashEpisode() {
        ParsedName parsed = FileNameParser.parse("地狱乐 #13 (BD).mkv");
        assertEquals("地狱乐", parsed.title());
        assertEquals(13, parsed.episode());
    }

    @Test
    void stripsTrailingSeasonFromTitle() {
        ParsedName parsed = FileNameParser.parse("地狱乐 S1.mkv");
        assertEquals("地狱乐", parsed.title());
    }

    @Test
    void parsesDashEpisode() {
        ParsedName parsed = FileNameParser.parse("Jigokuraku - 13.mkv");
        assertEquals("Jigokuraku", parsed.title());
        assertEquals(13, parsed.episode());
    }

    @Test
    void parsesEpisodeRange() {
        ParsedName parsed = FileNameParser.parse("2007 EP18-21 BD1080P English - BDYS.mkv");
        assertEquals(18, parsed.episode());
        assertTrue(parsed.isEpisode());
    }

    @Test
    void treatsEpisodeNumberWithSuffixAsWeak() {
        assertTrue(FolderHints.isWeakTitle("36完"));
        assertTrue(FolderHints.isWeakTitle("12集"));
        assertTrue(FolderHints.isWeakTitle("第12话"));
        assertFalse(FolderHints.isWeakTitle("乔家的儿女"));
    }

    @Test
    void stripsCollectionNumberPrefix() {
        ParsedName a = FileNameParser.parse("19、借物少女艾莉缇2010.mp4");
        assertEquals(2010, a.year());
        assertTrue(a.title().contains("借物少女"), a.title());

        ParsedName b = FileNameParser.parse("117.借东西的小人阿莉埃蒂.mp4");
        assertTrue(b.title().contains("借东西"), b.title());
    }

    @Test
    void keepsNumericMovieTitles() {
        assertEquals("1917", FileNameParser.parse("1917.2019.1080p.mkv").title());
        assertEquals("2012", FileNameParser.parse("2012.mkv").title());
    }

    @Test
    void parsesBareNumberEpisode() {
        ParsedName parsed = FileNameParser.parse("01 HD.mkv");
        assertEquals(1, parsed.episode());
        assertTrue(FolderHints.isWeakTitle(parsed.title()));
    }

    @Test
    void keepsMovieStartingWithNumberAndWord() {
        ParsedName parsed = FileNameParser.parse("12 Angry Men (1957).mkv");
        assertNull(parsed.episode());
        assertTrue(parsed.title().contains("Angry Men"), parsed.title());
    }

    @Test
    void parsesEpisodeOnlyNameHasNoTitle() {
        // 真实网盘里非常常见：S09E10 AMZN DDP5 1.mkv，片名在父目录上
        ParsedName parsed = FileNameParser.parse("S09E10 AMZN DDP5 1.mkv");
        assertEquals(9, parsed.season());
        assertEquals(10, parsed.episode());
        assertTrue(FolderHints.isWeakTitle(parsed.title()));
    }
}
package com.cinewall.scan;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExtrasFilterTest {

    @Test
    void detectsCreditlessOpening() {
        assertTrue(ExtrasFilter.isExtra("地獄楽 ノンクレジットOP (BD 1920x1080).mkv", "/a/b/x.mkv"));
    }

    @Test
    void detectsCommonExtrasTokens() {
        assertTrue(ExtrasFilter.isExtra("NCOP.mkv", "/a/b/x.mkv"));
        assertTrue(ExtrasFilter.isExtra("Show S01E01 特典.mkv", "/a/b/x.mkv"));
        assertTrue(ExtrasFilter.isExtra("movie-trailer.mp4", "/a/b/x.mkv"));
    }

    @Test
    void doesNotFalsePositiveOnNormalTitles() {
        assertFalse(ExtrasFilter.isExtra("Spider-Man (2002).mkv", "/a/b/x.mkv"));
        assertFalse(ExtrasFilter.isExtra("Mob Psycho 100 REIGEN.mkv", "/a/b/x.mkv"));
        assertFalse(ExtrasFilter.isExtra("地狱乐 S01E01.mkv", "/a/b/x.mkv"));
    }
}
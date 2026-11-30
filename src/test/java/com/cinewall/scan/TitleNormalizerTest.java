package com.cinewall.scan;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TitleNormalizerTest {

    @Test
    void stripsInterleavedLetters() {
        List<String> queries = TitleNormalizer.queries("黑钱圣d");
        assertTrue(queries.contains("黑钱圣"), queries.toString());
    }

    @Test
    void splitsMixedChineseAndEnglish() {
        List<String> queries = TitleNormalizer.queries("恐怖游轮 Triangle");
        assertTrue(queries.contains("恐怖游轮"), queries.toString());
        assertTrue(queries.contains("Triangle"), queries.toString());
    }

    @Test
    void removesSpacesBetweenCjk() {
        List<String> queries = TitleNormalizer.queries("女 儿 的 家");
        assertTrue(queries.contains("女儿的家"), queries.toString());
    }

    @Test
    void dropsPureQualityTokens() {
        List<String> queries = TitleNormalizer.queries("1080P");
        assertTrue(queries.isEmpty(), queries.toString());
    }

    @Test
    void keepsOriginalFirst() {
        List<String> queries = TitleNormalizer.queries("地狱乐");
        assertEquals("地狱乐", queries.get(0));
    }
}
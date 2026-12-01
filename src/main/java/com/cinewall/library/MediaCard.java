package com.cinewall.library;

import java.util.List;

import java.util.List;

public record MediaCard(
        Long id,
        String title,
        Integer year,
        String type,
        String posterUrl,
        String backdropUrl,
        Double rating,
        long fileCount,
        String status,
        String subtitle,
        List<Integer> genres,
        /** 是否拿到了 TMDB 真海报（false 表示只有本地生成的占位图） */
        boolean realPoster) {
}
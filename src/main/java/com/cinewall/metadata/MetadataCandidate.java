package com.cinewall.metadata;

import com.cinewall.library.MediaType;

import java.util.List;

/**
 * 归一化后的元数据候选，屏蔽掉 TMDB / Bangumi / 豆瓣等数据源的差异。
 */
public record MetadataCandidate(
        Long externalId,
        String title,
        String originalTitle,
        Integer year,
        String overview,
        String posterPath,
        String backdropPath,
        Double rating,
        MediaType type,
        Double popularity,
        List<Integer> genreIds) {
}
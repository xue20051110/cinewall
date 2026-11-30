package com.cinewall.library;

public record MediaFileDto(
        Long id,
        String fileName,
        Integer season,
        Integer episode,
        long size,
        String streamUrl,
        String locationUrl,
        String path) {
}
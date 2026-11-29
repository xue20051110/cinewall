package com.cinewall.library;

import java.util.List;

public record MediaDetail(
        MediaCard card,
        String originalTitle,
        String overview,
        List<MediaFileDto> files) {
}
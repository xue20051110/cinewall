package com.cinewall.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "cinewall")
public record AppProperties(
        String libraryRoot,
        String dataDir,
        long minFileSizeMb,
        List<String> videoExtensions,
        Tmdb tmdb) {

    public record Tmdb(String apiKey, String baseUrl, String imageBaseUrl, String language) {

        public boolean enabled() {
            return apiKey != null && !apiKey.isBlank();
        }
    }
}
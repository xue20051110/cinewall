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

    public record Tmdb(String apiKey, String baseUrl, String imageBaseUrl, String backdropBaseUrl,
                       String language, String proxyHost, Integer proxyPort) {

        public boolean enabled() {
            return apiKey != null && !apiKey.isBlank();
        }

        public boolean proxyEnabled() {
            return proxyHost != null && !proxyHost.isBlank() && proxyPort != null && proxyPort > 0;
        }
    }
}
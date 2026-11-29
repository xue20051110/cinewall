package com.cinewall.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "cinewall")
public record AppProperties(
        String libraryRoot,
        String dataDir,
        long minFileSizeMb,
        List<String> videoExtensions,
        Tmdb tmdb,
        Storage storage,
        Webdav webdav) {

    /** local | webdav */
    public record Storage(String type) {
    }

    /** OpenList 的 WebDAV 入口，比如 http://127.0.0.1:5244/dav */
    public record Webdav(String url, String username, String password) {
    }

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
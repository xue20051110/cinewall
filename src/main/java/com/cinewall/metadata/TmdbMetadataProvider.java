package com.cinewall.metadata;

import com.cinewall.config.AppProperties;
import com.cinewall.library.MediaType;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

/**
 * TMDB 搜索。没配 api-key 时直接返回空列表，由上层走"本地解析"模式。
 */
@Component
public class TmdbMetadataProvider implements MetadataProvider {

    private static final Logger log = LoggerFactory.getLogger(TmdbMetadataProvider.class);

    private final AppProperties.Tmdb cfg;
    private final RestClient http;

    public TmdbMetadataProvider(AppProperties props) {
        this.cfg = props.tmdb();
        this.http = RestClient.builder()
                .baseUrl(cfg.baseUrl())
                .requestFactory(HttpClients.requestFactory(cfg, 5_000, 10_000))
                .build();
    }

    @Override
    public String name() {
        return "tmdb";
    }

    @Override
    public List<MetadataCandidate> search(String query, Integer year, MediaType type) {
        if (!cfg.enabled() || query == null || query.isBlank()) {
            return List.of();
        }
        JsonNode root;
        try {
            root = http.get().uri(uri -> {
                var builder = uri.path(type == MediaType.MOVIE ? "/search/movie" : "/search/tv")
                        .queryParam("api_key", cfg.apiKey())
                        .queryParam("language", cfg.language())
                        .queryParam("include_adult", false)
                        .queryParam("query", query);
                if (year != null) {
                    builder.queryParam(type == MediaType.MOVIE ? "year" : "first_air_date_year", year);
                }
                return builder.build();
            }).retrieve().body(JsonNode.class);
        } catch (Exception e) {
            log.warn("TMDB search failed for [{}]: {}", query, e.getMessage());
            return List.of();
        }
        if (root == null || !root.has("results")) {
            return List.of();
        }
        List<MetadataCandidate> out = new ArrayList<>();
        for (JsonNode node : root.get("results")) {
            Long id = node.hasNonNull("id") ? node.get("id").asLong() : null;
            String title = type == MediaType.MOVIE ? text(node, "title") : text(node, "name");
            String original = type == MediaType.MOVIE ? text(node, "original_title") : text(node, "original_name");
            String date = type == MediaType.MOVIE ? text(node, "release_date") : text(node, "first_air_date");
            Integer releaseYear = null;
            if (date != null && date.length() >= 4) {
                try {
                    releaseYear = Integer.valueOf(date.substring(0, 4));
                } catch (NumberFormatException ignored) {
                    // 日期缺失时忽略
                }
            }
            Double rating = node.hasNonNull("vote_average") ? node.get("vote_average").asDouble() : null;
            Double popularity = node.hasNonNull("popularity") ? node.get("popularity").asDouble() : null;
            List<Integer> genreIds = new ArrayList<>();
            JsonNode genres = node.get("genre_ids");
            if (genres != null && genres.isArray()) {
                for (JsonNode g : genres) {
                    genreIds.add(g.asInt());
                }
            }
            out.add(new MetadataCandidate(id, title, original, releaseYear,
                    text(node, "overview"), text(node, "poster_path"), text(node, "backdrop_path"),
                    rating, type, popularity, genreIds));
        }
        return out;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String s = value.asText();
        return s.isBlank() ? null : s;
    }
}
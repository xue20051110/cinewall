package com.cinewall.metadata;

import com.cinewall.library.MediaType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.List;

/**
 * 脏名字 → 元数据的映射缓存。
 *
 * <p>同一个"防和谐"别名第二次出现时直接命中，不再调 TMDB / LLM。
 * 这是整条识别链路里性价比最高的一层。
 */
@Entity
@Table(name = "name_mapping",
        uniqueConstraints = @UniqueConstraint(name = "uk_name_mapping_raw", columnNames = "raw_key"))
public class NameMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 归一化后的脏名字 + 类型，例如 "黑钱圣|SHOW" */
    @Column(name = "raw_key", nullable = false, length = 512)
    private String rawKey;

    /** 原始脏名字，方便排查 */
    @Column(length = 512)
    private String rawTitle;

    private Long externalId;
    private String title;
    private String originalTitle;

    /** 注意：不能叫 year，H2 里是保留字 */
    @Column(name = "release_year")
    private Integer releaseYear;

    @Column(length = 4000)
    private String overview;

    private String posterPath;
    private String backdropPath;
    private Double rating;

    @Column(length = 200)
    private String genreIds;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private MediaType type;

    private double confidence;

    @Column(nullable = false)
    private Instant updatedAt = Instant.now();

    protected NameMapping() {
    }

    public NameMapping(String rawKey, String rawTitle) {
        this.rawKey = rawKey;
        this.rawTitle = rawTitle;
    }

    public void apply(MetadataCandidate candidate, double confidence) {
        this.externalId = candidate.externalId();
        this.title = candidate.title();
        this.originalTitle = candidate.originalTitle();
        this.releaseYear = candidate.year();
        this.overview = candidate.overview();
        this.posterPath = candidate.posterPath();
        this.backdropPath = candidate.backdropPath();
        this.rating = candidate.rating();
        this.type = candidate.type();
        this.genreIds = candidate.genreIds() == null ? null
                : candidate.genreIds().stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse(null);
        this.confidence = confidence;
        this.updatedAt = Instant.now();
    }

    public MetadataCandidate toCandidate() {
        return new MetadataCandidate(externalId, title, originalTitle, releaseYear, overview,
                posterPath, backdropPath, rating, type, null, parseGenres(genreIds));
    }

    public String getRawKey() {
        return rawKey;
    }

    public String getRawTitle() {
        return rawTitle;
    }

    public double getConfidence() {
        return confidence;
    }

    private static List<Integer> parseGenres(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        List<Integer> out = new java.util.ArrayList<>();
        for (String part : csv.split(",")) {
            try {
                out.add(Integer.parseInt(part.trim()));
            } catch (NumberFormatException ignored) {
                // 忽略脏数据
            }
        }
        return out;
    }
}
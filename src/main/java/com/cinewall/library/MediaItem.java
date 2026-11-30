package com.cinewall.library;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * 影视条目：一部电影，或一部剧（剧的多集挂在 MediaFile 上）。
 */
@Entity
@Table(name = "media_item", indexes = {
        @Index(name = "idx_media_item_tmdb", columnList = "tmdb_id", unique = true),
        @Index(name = "idx_media_item_title", columnList = "title")
})
public class MediaItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MediaType type = MediaType.MOVIE;

    @Column(nullable = false)
    private String title;

    private String originalTitle;

    private Integer releaseYear;

    @Column(length = 4000)
    private String overview;

    /** TMDB 的海报相对路径，如 /abc123.jpg */
    private String tmdbPosterPath;

    /** 本地缓存的文件名，如 tmdb-123.jpg / local-45.svg */
    private String posterFile;

    /** TMDB 的横版剧照相对路径 */
    private String tmdbBackdropPath;

    /** 本地缓存的横版图文件名 */
    private String backdropFile;

    private Double rating;

    private Long tmdbId;

    /** TMDB 类型 id，逗号分隔，如 "16,35"（16=动画） */
    @Column(length = 200)
    private String genreIds;

    /**
     * 来源目录（文件所在文件夹）。
     * 同一目录下的剧集天然属于同一部剧，没刮削成功时用它分组，不依赖 TMDB。
     */
    @Column(length = 1024)
    private String folderKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MatchStatus status = MatchStatus.UNMATCHED;

    private Double confidence;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false)
    private Instant updatedAt = Instant.now();

    protected MediaItem() {
    }

    public MediaItem(MediaType type, String title) {
        this.type = type;
        this.title = title;
    }

    public Long getId() {
        return id;
    }

    public MediaType getType() {
        return type;
    }

    public void setType(MediaType type) {
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getOriginalTitle() {
        return originalTitle;
    }

    public void setOriginalTitle(String originalTitle) {
        this.originalTitle = originalTitle;
    }

    public Integer getReleaseYear() {
        return releaseYear;
    }

    public void setReleaseYear(Integer releaseYear) {
        this.releaseYear = releaseYear;
    }

    public String getOverview() {
        return overview;
    }

    public void setOverview(String overview) {
        this.overview = overview;
    }

    public String getTmdbPosterPath() {
        return tmdbPosterPath;
    }

    public void setTmdbPosterPath(String tmdbPosterPath) {
        this.tmdbPosterPath = tmdbPosterPath;
    }

    public String getPosterFile() {
        return posterFile;
    }

    public void setPosterFile(String posterFile) {
        this.posterFile = posterFile;
    }

    public String getBackdropFile() {
        return backdropFile;
    }

    public void setBackdropFile(String backdropFile) {
        this.backdropFile = backdropFile;
    }

    public String getTmdbBackdropPath() {
        return tmdbBackdropPath;
    }

    public void setTmdbBackdropPath(String tmdbBackdropPath) {
        this.tmdbBackdropPath = tmdbBackdropPath;
    }

    public Double getRating() {
        return rating;
    }

    public void setRating(Double rating) {
        this.rating = rating;
    }

    public String getFolderKey() {
        return folderKey;
    }

    public void setFolderKey(String folderKey) {
        this.folderKey = folderKey;
    }

    public String getGenreIds() {
        return genreIds;
    }

    public void setGenreIds(String genreIds) {
        this.genreIds = genreIds;
    }

    public Long getTmdbId() {
        return tmdbId;
    }

    public void setTmdbId(Long tmdbId) {
        this.tmdbId = tmdbId;
    }

    public MatchStatus getStatus() {
        return status;
    }

    public void setStatus(MatchStatus status) {
        this.status = status;
    }

    public Double getConfidence() {
        return confidence;
    }

    public void setConfidence(Double confidence) {
        this.confidence = confidence;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void touch() {
        this.updatedAt = Instant.now();
    }
}
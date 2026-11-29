package com.cinewall.library;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * 一个物理视频文件。M0 是本机路径，M1 换成 OpenList 里的路径。
 */
@Entity
@Table(name = "media_file",
        uniqueConstraints = @UniqueConstraint(name = "uk_media_file_path", columnNames = "path"),
        indexes = @Index(name = "idx_media_file_item", columnList = "media_item_id"))
public class MediaFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long mediaItemId;

    @Column(nullable = false, length = 1024)
    private String path;

    private String fileName;

    private long size;

    private long modifiedAt;

    private Integer season;

    private Integer episode;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected MediaFile() {
    }

    public Long getId() {
        return id;
    }

    public Long getMediaItemId() {
        return mediaItemId;
    }

    public void setMediaItemId(Long mediaItemId) {
        this.mediaItemId = mediaItemId;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public long getSize() {
        return size;
    }

    public void setSize(long size) {
        this.size = size;
    }

    public long getModifiedAt() {
        return modifiedAt;
    }

    public void setModifiedAt(long modifiedAt) {
        this.modifiedAt = modifiedAt;
    }

    public Integer getSeason() {
        return season;
    }

    public void setSeason(Integer season) {
        this.season = season;
    }

    public Integer getEpisode() {
        return episode;
    }

    public void setEpisode(Integer episode) {
        this.episode = episode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
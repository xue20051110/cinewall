package com.cinewall.library;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MediaItemRepository extends JpaRepository<MediaItem, Long> {

    Optional<MediaItem> findByTmdbId(Long tmdbId);

    Optional<MediaItem> findFirstByTitleAndReleaseYear(String title, Integer releaseYear);

    Optional<MediaItem> findFirstByTitleAndReleaseYearAndType(String title, Integer releaseYear, MediaType type);

    Optional<MediaItem> findFirstByTitleAndType(String title, MediaType type);

    Optional<MediaItem> findFirstByFolderKeyAndType(String folderKey, MediaType type);
}
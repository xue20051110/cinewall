package com.cinewall.library;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MediaFileRepository extends JpaRepository<MediaFile, Long> {

    Optional<MediaFile> findByPath(String path);

    List<MediaFile> findByMediaItemIdOrderBySeasonAscEpisodeAsc(Long mediaItemId);

    long countByMediaItemId(Long mediaItemId);
}
package com.cinewall.library;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WatchHistoryRepository extends JpaRepository<WatchHistory, Long> {

    Optional<WatchHistory> findByMediaFileId(Long mediaFileId);

    List<WatchHistory> findAllByOrderByUpdatedAtDesc(org.springframework.data.domain.Pageable pageable);
}
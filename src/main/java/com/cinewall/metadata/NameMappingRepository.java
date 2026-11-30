package com.cinewall.metadata;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface NameMappingRepository extends JpaRepository<NameMapping, Long> {

    Optional<NameMapping> findByRawKey(String rawKey);
}
package com.cinewall.metadata;

import com.cinewall.library.MediaType;

import java.util.List;

public interface MetadataProvider {

    String name();

    List<MetadataCandidate> search(String query, Integer year, MediaType type);
}
package com.cinewall.library;

public record ScanResult(
        int scanned,
        int added,
        int updated,
        int skipped,
        int failed,
        long tookMs,
        String message) {
}
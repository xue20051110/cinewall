package com.cinewall.library;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 扫描进度（单例，因为本项目是单人使用）。
 *
 * <p>扫描分两个阶段：
 * <ol>
 *   <li>LISTING：遍历网盘目录，这阶段还不知道总数</li>
 *   <li>MATCHING：逐个文件识别，这阶段有确定的总数，可以算百分比</li>
 * </ol>
 */
@Component
public class ScanProgress {

    public enum Phase {
        IDLE, LISTING, MATCHING, DONE, FAILED
    }

    private volatile Phase phase = Phase.IDLE;
    private volatile int total;
    private volatile int processed;
    private volatile int added;
    private volatile int filtered;
    private volatile int failed;
    private volatile int unmatched;
    private volatile String message = "";
    private volatile Instant startedAt = Instant.now();
    private volatile Instant finishedAt;

    private final AtomicInteger counter = new AtomicInteger();

    public void startListing() {
        phase = Phase.LISTING;
        total = 0;
        processed = 0;
        added = 0;
        filtered = 0;
        failed = 0;
        unmatched = 0;
        message = "正在遍历存储目录…";
        startedAt = Instant.now();
        finishedAt = null;
        counter.set(0);
    }

    public void startMatching(int totalFiles) {
        phase = Phase.MATCHING;
        total = totalFiles;
        message = "正在识别影片…";
    }

    /** AI 重新识别未匹配条目：复用 MATCHING 阶段，前端进度条不用改 */
    public void startRematch(int totalItems) {
        phase = Phase.MATCHING;
        total = totalItems;
        processed = 0;
        added = 0;
        filtered = 0;
        failed = 0;
        unmatched = 0;
        message = "AI 正在重新识别…";
        startedAt = Instant.now();
        finishedAt = null;
        counter.set(0);
    }

    public void tick() {
        processed = counter.incrementAndGet();
    }

    public void stats(int added, int filtered, int failed, int unmatched) {
        this.added = added;
        this.filtered = filtered;
        this.failed = failed;
        this.unmatched = unmatched;
    }

    public void done(String message) {
        phase = Phase.DONE;
        this.message = message;
        finishedAt = Instant.now();
    }

    public void fail(String message) {
        phase = Phase.FAILED;
        this.message = message;
        finishedAt = Instant.now();
    }

    public boolean running() {
        return phase == Phase.LISTING || phase == Phase.MATCHING;
    }

    public record Snapshot(boolean running, String phase, int total, int processed,
                           int added, int filtered, int failed, int unmatched,
                           int percent, String message, long elapsedMs) {
    }

    public Snapshot snapshot() {
        int percent = 0;
        if (phase == Phase.MATCHING && total > 0) {
            percent = Math.min(100, (int) (processed * 100L / total));
        } else if (phase == Phase.DONE) {
            percent = 100;
        }
        long elapsed = (finishedAt == null ? Instant.now() : finishedAt).toEpochMilli() - startedAt.toEpochMilli();
        return new Snapshot(running(), phase.name(), total, processed, added, filtered, failed,
                unmatched, percent, message, Math.max(0, elapsed));
    }
}
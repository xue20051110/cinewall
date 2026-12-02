package com.cinewall.library;

import com.cinewall.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 观看记录：网页端已经删除，进度靠 mpv 的 Lua 脚本写一个临时文件、后端定时读取。
 *
 * <p>为什么不用 IPC / HTTP：mpv 的 Lua 没有自带 HTTP 客户端，而 Windows 命名管道在 Java 里要多引一个库。
 * 让脚本把进度写进 {@code %TEMP%\cinewall-mpv.txt}，后端每 10 秒读一次，最简单也最稳。
 */
@Service
public class WatchHistoryService {

    private static final Logger log = LoggerFactory.getLogger(WatchHistoryService.class);
    private static final int MAX_ROWS = 60;

    private final WatchHistoryRepository history;
    private final MediaFileRepository files;
    private final MediaItemRepository items;
    private final AppProperties props;

    private String lastSeen = "";

    public WatchHistoryService(WatchHistoryRepository history, MediaFileRepository files,
                               MediaItemRepository items, AppProperties props) {
        this.history = history;
        this.files = files;
        this.items = items;
        this.props = props;
    }

    public record RecentItem(Long itemId, Long fileId, String title, String posterUrl,
                             String backdropUrl, Integer season, Integer episode,
                             long positionMs, long durationMs, long updatedAt) {
    }

    public void record(Long fileId, long positionMs, long durationMs) {
        MediaFile file = files.findById(fileId).orElse(null);
        if (file == null || positionMs <= 0) {
            return;
        }
        WatchHistory row = history.findByMediaFileId(fileId).orElseGet(WatchHistory::new);
        row.setMediaFileId(fileId);
        row.setMediaItemId(file.getMediaItemId());
        row.setPositionMs(positionMs);
        row.setDurationMs(durationMs);
        row.setSeason(file.getSeason());
        row.setEpisode(file.getEpisode());
        row.setFileName(file.getFileName());
        row.setUpdatedAt(Instant.now());
        history.save(row);
        prune();
    }

    private void prune() {
        long count = history.count();
        if (count <= MAX_ROWS) {
            return;
        }
        List<WatchHistory> all = history.findAllByOrderByUpdatedAtDesc(PageRequest.of(0, (int) count));
        for (int i = MAX_ROWS; i < all.size(); i++) {
            history.delete(all.get(i));
        }
    }

    public List<RecentItem> recent(int limit) {
        List<WatchHistory> rows = history.findAllByOrderByUpdatedAtDesc(PageRequest.of(0, limit));
        List<RecentItem> out = new ArrayList<>();
        for (WatchHistory row : rows) {
            MediaItem item = items.findById(row.getMediaItemId()).orElse(null);
            if (item == null) {
                continue;
            }
            String version = "?v=" + item.getUpdatedAt().toEpochMilli();
            String poster = item.getPosterFile() == null ? null : "/posters/" + item.getPosterFile() + version;
            String backdrop = item.getBackdropFile() == null ? null : "/posters/" + item.getBackdropFile() + version;
            out.add(new RecentItem(item.getId(), row.getMediaFileId(), item.getTitle(),
                    poster, backdrop, row.getSeason(), row.getEpisode(),
                    row.getPositionMs(), row.getDurationMs(), row.getUpdatedAt().toEpochMilli()));
        }
        return out;
    }

    /** 续播秒数：看了一点（>30 秒）且没看完（<95%）才续播 */
    public Optional<Integer> resumeSeconds(Long fileId) {
        return history.findByMediaFileId(fileId).flatMap(row -> {
            long pos = row.getPositionMs();
            long dur = row.getDurationMs();
            if (pos < 30_000) {
                return Optional.empty();
            }
            if (dur > 0 && pos > dur * 0.95) {
                return Optional.empty();
            }
            return Optional.of((int) (pos / 1000));
        });
    }

    /** 定时读取 mpv 脚本写出的进度文件（3 秒一次，只是 stat 一个文件，开销可以忽略） */
    @Scheduled(fixedDelay = 3_000, initialDelay = 5_000)
    public void pollMpvProgress() {
        Path file = progressFile();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            String content = Files.readString(file, StandardCharsets.UTF_8).trim();
            if (content.isEmpty() || content.equals(lastSeen)) {
                return;
            }
            lastSeen = content;
            String[] parts = content.split("\\|");
            if (parts.length < 3) {
                return;
            }
            long fileId = Long.parseLong(parts[0].trim());
            long pos = (long) (Double.parseDouble(parts[1].trim()) * 1000);
            long dur = (long) (Double.parseDouble(parts[2].trim()) * 1000);
            record(fileId, pos, dur);
        } catch (Exception e) {
            log.debug("读取 mpv 进度失败：{}", e.getMessage());
        }
    }

    private Path progressFile() {
        String tmp = System.getenv("TEMP");
        if (tmp == null || tmp.isBlank()) {
            tmp = System.getProperty("java.io.tmpdir");
        }
        return Path.of(tmp, "cinewall-mpv.txt");
    }

    /**
     * 把进度上报脚本装进 mpv 的 scripts 目录（只在启用本机播放器时）。
     * 脚本每 10 秒把 "文件id|当前秒数|总秒数" 写到临时文件。
     */
    @jakarta.annotation.PostConstruct
    public void installMpvScript() {
        if (props.player() == null || !props.player().enabled()) {
            return;
        }
        String appData = System.getenv("APPDATA");
        if (appData == null || appData.isBlank()) {
            return;
        }
        Path dir = Path.of(appData, "mpv", "scripts");
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("cinewall.lua"), LUA_SCRIPT, StandardCharsets.UTF_8);
            log.info("已安装 mpv 进度上报脚本：{}", dir.resolve("cinewall.lua"));
        } catch (IOException e) {
            log.warn("安装 mpv 进度脚本失败：{}", e.getMessage());
        }
    }

    private static final String LUA_SCRIPT = """
            -- 由「小雪影视墙」自动生成：把播放进度写到 %TEMP%\\cinewall-mpv.txt
            local sep = package.config:sub(1,1)
            local tmp = os.getenv("TEMP") or "."
            local out = tmp .. sep .. "cinewall-mpv.txt"
            local last = 0

            local function write_progress()
              local path = mp.get_property("path", "")
              local id = string.match(path, "/api/stream/(%d+)")
              if not id then return end
              local pos = mp.get_property_number("time-pos", 0) or 0
              local dur = mp.get_property_number("duration", 0) or 0
              local f = io.open(out, "w")
              if f then
                f:write(id .. "|" .. string.format("%.0f", pos) .. "|" .. string.format("%.0f", dur))
                f:close()
              end
            end

            mp.observe_property("time-pos", "number", function(_, pos)
              local now = os.time()
              if pos and now - last >= 5 then
                last = now
                write_progress()
              end
            end)

            mp.register_event("file-loaded", write_progress)
            mp.register_event("end-file", write_progress)
            """;
}
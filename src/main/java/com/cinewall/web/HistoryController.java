package com.cinewall.web;

import com.cinewall.library.WatchHistoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class HistoryController {

    private final WatchHistoryService history;

    public HistoryController(WatchHistoryService history) {
        this.history = history;
    }

    public record RecordRequest(Long fileId, long positionMs, long durationMs) {
    }

    @GetMapping("/history")
    public List<WatchHistoryService.RecentItem> recent(@RequestParam(defaultValue = "20") int limit) {
        return history.recent(Math.min(Math.max(limit, 1), 60));
    }

    @PostMapping("/history")
    public Map<String, Object> record(@RequestBody RecordRequest request) {
        history.record(request.fileId(), request.positionMs(), request.durationMs());
        return Map.of("ok", true);
    }
}
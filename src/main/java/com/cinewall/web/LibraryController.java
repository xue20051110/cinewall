package com.cinewall.web;

import com.cinewall.config.AppProperties;
import com.cinewall.library.LibraryService;
import com.cinewall.library.MediaCard;
import com.cinewall.library.MediaDetail;
import com.cinewall.library.RematchResult;
import com.cinewall.library.ScanProgress;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api")
public class LibraryController {

    private final LibraryService library;
    private final AppProperties props;
    private final ScanProgress progress;
    private final com.cinewall.playback.ExternalPlayer player;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public LibraryController(LibraryService library, AppProperties props, ScanProgress progress,
                             com.cinewall.playback.ExternalPlayer player) {
        this.library = library;
        this.props = props;
        this.progress = progress;
        this.player = player;
    }

    @GetMapping("/library")
    public List<MediaCard> library() {
        return library.cards();
    }

    @GetMapping("/media/{id}")
    public MediaDetail detail(@PathVariable Long id) {
        return library.detail(id);
    }

    /** 单条重新识别：详情页里发现匹配错了，点一下就地修；带 title 表示用户手动指定片名 */
    @PostMapping("/media/{id}/rematch")
    public java.util.Map<String, Object> rematchOne(@PathVariable Long id,
                                                    @RequestParam(required = false) String title) {
        boolean ok = library.rematchItem(id, title);
        return Map.of("ok", ok);
    }

    /** 重新下载全部海报与背景图（改了图片规格后用） */
    @PostMapping("/library/refetch-images")
    public java.util.Map<String, Object> refetchImages() {
        return Map.of("count", library.refetchImages());
    }

    /** 只重新识别未匹配的条目（配置完 AI 之后用，不用全量重扫） */
    @PostMapping("/library/rematch")
    public RematchResult rematch(@RequestParam(defaultValue = "false") boolean async) {
        if (!async) {
            return library.rematch();
        }
        if (progress.running()) {
            return new RematchResult(0, 0);
        }
        executor.submit(() -> {
            try {
                library.rematch();
            } catch (Exception e) {
                progress.fail("AI 识别失败：" + e.getMessage());
            }
        });
        return new RematchResult(0, 0);
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of(
                "libraryRoot", Path.of(props.libraryRoot()).toAbsolutePath().normalize().toString(),
                "tmdbEnabled", props.tmdb().enabled(),
                "externalPlayer", player.info(),
                "version", "0.1.0");
    }
}
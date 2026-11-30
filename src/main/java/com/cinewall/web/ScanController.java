package com.cinewall.web;

import com.cinewall.library.LibraryService;
import com.cinewall.library.ScanProgress;
import com.cinewall.library.ScanResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api")
public class ScanController {

    private final LibraryService library;
    private final ScanProgress progress;
    /** 注意：不能放进 try-with-resources —— close() 会等任务跑完，把异步变成同步 */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public ScanController(LibraryService library, ScanProgress progress) {
        this.library = library;
        this.progress = progress;
    }

    /**
     * @param async true = 立即返回，后台扫描，前端轮询 /api/scan/status 看进度
     */
    @PostMapping("/scan")
    public ScanResult scan(@RequestParam(defaultValue = "false") boolean reset,
                           @RequestParam(defaultValue = "false") boolean async) {
        if (!async) {
            return library.scan(reset);
        }
        if (progress.running()) {
            return new ScanResult(0, 0, 0, 0, 0, 0, "已有扫描任务在跑，请稍候");
        }
        executor.submit(() -> {
            try {
                library.scan(reset);
            } catch (Exception e) {
                progress.fail("扫描失败：" + e.getMessage());
            }
        });
        return new ScanResult(0, 0, 0, 0, 0, 0, "已开始扫描");
    }

    @GetMapping("/scan/status")
    public ScanProgress.Snapshot status() {
        return progress.snapshot();
    }
}
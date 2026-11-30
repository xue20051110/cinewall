package com.cinewall.ai;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 配置接口。
 *
 * <p>注意：GET 永远只返回掩码，明文 key 只存在于"保存这一刻"的内存里。
 */
@RestController
@RequestMapping("/api/ai")
public class AiSettingsController {

    private final AiSettingsService service;

    public AiSettingsController(AiSettingsService service) {
        this.service = service;
    }

    @GetMapping("/settings")
    public AiSettingsService.View view() {
        return service.view();
    }

    @PutMapping("/settings")
    public AiSettingsService.View save(@RequestBody AiSettingsService.Request request) {
        return service.save(request);
    }

    @DeleteMapping("/settings")
    public void clear() {
        service.clear();
    }

    @PostMapping("/test")
    public AiSettingsService.TestResult test(@RequestBody AiSettingsService.Request request) {
        return service.test(request);
    }
}
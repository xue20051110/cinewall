package com.cinewall.agent;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/agent")
public class RepairController {

    private final RepairService service;

    public RepairController(RepairService service) {
        this.service = service;
    }

    /** 待修复列表 */
    @GetMapping("/pending")
    public List<RepairService.PendingItem> pending(@RequestParam(defaultValue = "30") int limit) {
        return service.pending(Math.min(Math.max(limit, 1), 100));
    }

    /** 让 agent 出一条建议（不写库） */
    @PostMapping("/plan")
    public RepairService.PlanView plan(@RequestParam Long itemId) {
        return service.plan(itemId);
    }

    /** 用户确认后执行 */
    @PostMapping("/apply")
    public RepairService.ApplyResult apply(@RequestParam Long itemId,
                                           @RequestParam Long tmdbId,
                                           @RequestParam(required = false) String title,
                                           @RequestParam(required = false) Integer year,
                                           @RequestParam(required = false) String type,
                                           @RequestParam(required = false) Double confidence) {
        return service.apply(itemId, tmdbId, title, year, type, confidence);
    }

    /** 最近的 agent 操作记录 */
    @GetMapping("/actions")
    public List<AgentAction> actions() {
        return service.recentActions();
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("enabled", service.pending(1) != null);
    }
}
package com.cinewall.agent;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 检索质量自检：不依赖 LLM，纯粹量"召回"这一层。
 *
 * <p>方法：随机抽 N 部有类型的片子，用它自己的类型名当查询词，
 * 看它能不能出现在 top-10 里。这测的是 recall@10，
 * 比"感觉挺准"这种主观评价靠谱，也能在改动后快速回归。
 */
@RestController
@RequestMapping("/api/agent")
public class EvalController {

    private final LibraryRetriever retriever;

    public EvalController(LibraryRetriever retriever) {
        this.retriever = retriever;
    }

    public record CaseResult(long id, String title, String query, boolean hit) {
    }

    @GetMapping("/eval")
    public Map<String, Object> eval(@RequestParam(defaultValue = "20") int sample) {
        List<LibraryRetriever.Candidate> all = retriever.all().stream()
                .filter(c -> !c.genres().isEmpty())
                .toList();
        if (all.isEmpty()) {
            return Map.of("total", 0, "hit", 0, "recall", 0.0, "cases", List.of());
        }
        int n = Math.min(Math.max(sample, 1), all.size());
        List<LibraryRetriever.Candidate> picked = new ArrayList<>(all);
        java.util.Collections.shuffle(picked, new Random(42)); // 固定种子，结果可复现
        List<CaseResult> cases = new ArrayList<>();
        int hit = 0;
        for (int i = 0; i < n; i++) {
            LibraryRetriever.Candidate target = picked.get(i);
            String query = target.genres().get(0);
            boolean found = retriever.recall(query, 10).stream()
                    .anyMatch(c -> c.id() == target.id());
            if (found) {
                hit++;
            }
            cases.add(new CaseResult(target.id(), target.title(), query, found));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", n);
        out.put("hit", hit);
        out.put("recall", Math.round(hit * 1000.0 / n) / 1000.0);
        out.put("metric", "recall@10（用类型名当作查询）");
        out.put("cases", cases);
        return out;
    }
}
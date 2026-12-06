package com.cinewall.agent;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * 「AI 找剧」的对话入口：一句话进来，判断是"找片"还是"问库"，然后走对应流程。
 */
@RestController
@RequestMapping("/api/agent")
public class ChatController {

    private final LibraryRetriever retriever;
    private final FindAgent findAgent;
    private final QaAgent qaAgent;

    public ChatController(LibraryRetriever retriever, FindAgent findAgent, QaAgent qaAgent) {
        this.retriever = retriever;
        this.findAgent = findAgent;
        this.qaAgent = qaAgent;
    }

    public record AskRequest(String message) {
    }

    public record ResultItem(long id, String title, Integer year, String rating, String posterUrl,
                             String reason, String type) {
    }

    public record AskResponse(String mode, String answer, List<ResultItem> items) {
    }

    @PostMapping("/chat")
    public AskResponse chat(@RequestBody AskRequest request) {
        String message = request == null || request.message() == null ? "" : request.message().trim();
        if (message.isEmpty()) {
            return new AskResponse("empty", "说点什么吧，比如「找几部悬疑片」", List.of());
        }
        if (isQuestion(message)) {
            return new AskResponse("answer", qaAgent.ask(message), List.of());
        }

        // 找片：召回 30 条 → 模型重排 → 返回卡片
        List<LibraryRetriever.Candidate> recalled = retriever.recall(message, 30);
        FindAgent.Rerank rerank = findAgent.rerank(message, recalled);
        List<ResultItem> items = new ArrayList<>();
        for (FindAgent.Pick pick : rerank.picks()) {
            recalled.stream()
                    .filter(c -> c.id() == pick.id())
                    .findFirst()
                    .ifPresent(c -> items.add(new ResultItem(
                            c.id(), c.title(), c.year(),
                            c.rating() == null ? null : String.valueOf(c.rating()),
                            c.posterUrl(), pick.reason(),
                            c.type())));
        }
        String answer = rerank.summary() == null || rerank.summary().isBlank()
                ? (items.isEmpty() ? "片库里没找到合适的，换个说法试试？" : "给你挑了几部：")
                : rerank.summary();
        return new AskResponse("find", answer, items);
    }

    /** 简单分流：问句 / 统计类走问答，其余走找片 */
    private static boolean isQuestion(String m) {
        if (m.contains("找") || m.contains("推荐") || m.contains("类似") || m.contains("想看")
                || m.contains("来点") || m.contains("挑")) {
            return false;
        }
        return m.contains("?") || m.contains("？") || m.contains("多少") || m.contains("几部")
                || m.contains("哪部") || m.contains("哪些") || m.contains("最高") || m.contains("最低")
                || m.contains("统计") || m.contains("看过") || m.contains("看到") || m.contains("上次")
                || m.contains("继续看") || m.contains("进度") || m.contains("记录")
                || m.contains("讲什么") || m.contains("简介") || m.contains("关系")
                || m.contains("主演") || m.contains("什么时候") || m.contains("有没有")
                || m.contains("哪年") || m.contains("几季") || m.contains("几集");
    }
}
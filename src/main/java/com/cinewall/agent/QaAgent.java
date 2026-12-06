package com.cinewall.agent;

import com.cinewall.ai.AiConfigResolver;
import com.cinewall.ai.ChatClientFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

/**
 * 「问片库」：带工具的回答。
 *
 * <p>和普通聊天机器人的区别：所有事实必须来自工具调用（真实片库数据），
 * 模型只负责组织和表达，不允许编"你库里有 200 部诺兰的片"。
 */
@Service
public class QaAgent {

    private static final Logger log = LoggerFactory.getLogger(QaAgent.class);

    private final AiConfigResolver resolver;
    private final ChatClientFactory factory;
    private final LibraryTools tools;

    public QaAgent(AiConfigResolver resolver, ChatClientFactory factory, LibraryTools tools) {
        this.resolver = resolver;
        this.factory = factory;
        this.tools = tools;
    }

    private static final String SYSTEM = """
            你是用户私人影视片库的助手。回答必须基于工具查到的真实数据。

            规则：
            1. 涉及数量、片名、年份、评分、类型、观看进度的问题，先调工具查，再回答。
            2. 工具没查到的，就直说"片库里没有"或"数据里看不出来"，不要猜。
            3. 回答简洁，中文，2-4 句话；涉及具体影片时用《》。
            4. 不要输出 JSON，直接说人话。
            """;

    public String ask(String question) {
        if (!resolver.resolve().enabled()) {
            return "还没有配置 AI，去右上角「AI 识别」里填一个 API Key 就能用了。";
        }
        try {
            AiConfigResolver.Effective effective = resolver.resolve();
            ChatClient client = factory.create(effective.baseUrl(), effective.apiKey(), effective.model());
            String answer = client.prompt()
                    .system(SYSTEM)
                    .user(question)
                    .tools(tools)
                    .call()
                    .content();
            return answer == null || answer.isBlank() ? "我没查到相关信息。" : answer.trim();
        } catch (Exception e) {
            log.warn("问答失败：{}", e.getMessage());
            return "AI 调用失败：" + e.getMessage();
        }
    }
}
package com.cinewall.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;

/**
 * AI 配置的读写与连通性测试。
 *
 * <p>铁律：**任何返回值都不含明文 key**，只给掩码。
 */
@Service
public class AiSettingsService {

    private static final Logger log = LoggerFactory.getLogger(AiSettingsService.class);

    public record View(boolean configured, String source, String provider, String baseUrl,
                       String model, String maskedKey, String message) {
    }

    public record Request(String provider, String baseUrl, String model, String apiKey) {
    }

    public record TestResult(boolean ok, long latencyMs, String message) {
    }

    private final AiSettingsRepository repository;
    private final CryptoService crypto;
    private final AiConfigResolver resolver;
    private final ChatClientFactory chatClientFactory;

    public AiSettingsService(AiSettingsRepository repository, CryptoService crypto,
                             AiConfigResolver resolver, ChatClientFactory chatClientFactory) {
        this.repository = repository;
        this.crypto = crypto;
        this.resolver = resolver;
        this.chatClientFactory = chatClientFactory;
    }

    public View view() {
        AiConfigResolver.Effective effective = resolver.resolve();
        if (!effective.enabled()) {
            return new View(false, effective.source(), null, null, null, null, effective.error());
        }
        if ("env".equals(effective.source())) {
            return new View(true, "env", "env", effective.baseUrl(), effective.model(),
                    mask(effective.apiKey()), "来自环境变量");
        }
        return new View(true, "db", effective.provider(), effective.baseUrl(), effective.model(),
                mask(effective.apiKey()), null);
    }

    public View save(Request request) {
        validate(request);
        AiSettings settings = repository.findById(AiSettings.SINGLETON_ID).orElseGet(AiSettings::new);
        settings.setProvider(request.provider());
        settings.setBaseUrl(trimSlash(request.baseUrl()));
        settings.setModel(request.model().trim());
        settings.setEncryptedKey(crypto.encrypt(request.apiKey().trim()));
        settings.touch();
        repository.save(settings);
        log.info("AI 配置已更新：provider={} model={}", request.provider(), request.model());
        return view();
    }

    public void clear() {
        repository.deleteById(AiSettings.SINGLETON_ID);
        log.info("AI 配置已清除");
    }

    public TestResult test(Request request) {
        validate(request);
        long start = System.currentTimeMillis();
        try {
            ChatClient client = chatClientFactory.create(trimSlash(request.baseUrl()),
                    request.apiKey().trim(), request.model().trim());
            String reply = AiCalls.withTimeout(Duration.ofSeconds(20), () -> client.prompt()
                    .user("只回复两个字符：OK")
                    .call()
                    .content(), null);
            long cost = System.currentTimeMillis() - start;
            if (reply == null) {
                return new TestResult(false, cost, "连接超时或失败（20 秒），请检查 Base URL、模型名和网络");
            }
            return new TestResult(true, cost, "连接成功，模型回复：" + safe(reply));
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            // 错误信息里可能带请求 URL，但不会带 key；仍然做一次兜底脱敏
            return new TestResult(false, cost, mask(message));
        }
    }

    private static void validate(Request request) {
        if (request == null) {
            throw new IllegalArgumentException("请求为空");
        }
        if (request.baseUrl() == null || !request.baseUrl().startsWith("http")) {
            throw new IllegalArgumentException("Base URL 必须以 http 开头");
        }
        if (request.model() == null || request.model().isBlank()) {
            throw new IllegalArgumentException("模型名不能为空");
        }
        if (request.apiKey() == null || request.apiKey().isBlank()) {
            throw new IllegalArgumentException("API Key 不能为空（Ollama 可以随便填）");
        }
    }

    private static String trimSlash(String url) {
        String u = url.trim();
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    /** 只展示首尾各 4 位 */
    public static String mask(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        if (value.length() <= 10) {
            return "****";
        }
        return value.substring(0, 4) + "****" + value.substring(value.length() - 4);
    }

    private static String safe(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        return trimmed.length() > 60 ? trimmed.substring(0, 60) : trimmed;
    }
}
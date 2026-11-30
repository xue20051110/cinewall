package com.cinewall.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按"当前生效的配置"动态构造 ChatClient。
 *
 * <p>为什么不用自动配置那个：它的 base-url / model 是启动时定死的，
 * 而我们的配置可能在网页上随时改，必须能重建。
 */
@Component
public class ChatClientFactory {

    private final Map<String, ChatClient> cache = new ConcurrentHashMap<>();

    public ChatClient create(String baseUrl, String apiKey, String model) {
        String cacheKey = baseUrl + "|" + model + "|" + Integer.toHexString(apiKey.hashCode());
        return cache.computeIfAbsent(cacheKey, key -> {
            OpenAiApi api = OpenAiApi.builder()
                    .baseUrl(baseUrl)
                    .apiKey(apiKey)
                    .build();
            OpenAiChatOptions options = OpenAiChatOptions.builder()
                    .model(model)
                    .temperature(0.0)
                    .build();
            ChatModel chatModel = OpenAiChatModel.builder()
                    .openAiApi(api)
                    .defaultOptions(options)
                    .build();
            return ChatClient.builder(chatModel).build();
        });
    }
}
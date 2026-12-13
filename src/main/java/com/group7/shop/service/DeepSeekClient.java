package com.group7.shop.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.group7.shop.common.AgentBusinessException;
import com.group7.shop.common.AgentErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;

/**
 * DeepSeek 国产大模型调用（迭代 6 阶段 4，邱圣洁）。
 * 无状态、超时 ≤10s；API key 配 application.yml 的 agent.deepseek.api-key（成本自理）。
 * 调用失败抛异常，由 AgentChatService 捕获后降级到本地 FAQ 兜底，不向买家暴露 500。
 */
@Component
public class DeepSeekClient {

    private static final String MODEL = "deepseek-flash";
    private static final int MAX_TOKENS = 800;

    private final RestClient restClient;
    private final String apiKey;

    public DeepSeekClient(@Value("${agent.deepseek.api-key:}") String apiKey,
                          @Value("${agent.deepseek.base-url:https://api.deepseek.com}") String baseUrl) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    /**
     * 调 DeepSeek 生成回复（单轮）。
     *
     * @throws AgentBusinessException key 未配置或返回异常时抛出
     */
    public String complete(String systemPrompt, String userQuestion) {
        return complete(List.of(new Message("system", systemPrompt), new Message("user", userQuestion)));
    }

    /**
     * 调 DeepSeek 生成回复（多轮）：传入完整消息列表，含 system / 历史对话 / 当前 user 问题。
     *
     * @throws AgentBusinessException key 未配置或返回异常时抛出
     */
    public String complete(List<Message> messages) {
        if (!isConfigured()) {
            throw new AgentBusinessException(AgentErrorCode.INTERNAL_ERROR,
                    "DeepSeek API key 未配置", "$.config.agent.deepseek.api-key");
        }
        ChatRequest body = new ChatRequest(MODEL, MAX_TOKENS, messages);
        ChatResponse resp = restClient.post()
                .uri("/chat/completions")
                .header("Authorization", "Bearer " + apiKey)
                .body(body)
                .retrieve()
                .body(ChatResponse.class);
        if (resp == null || resp.choices() == null || resp.choices().isEmpty()
                || resp.choices().get(0).message() == null) {
            throw new AgentBusinessException(AgentErrorCode.INTERNAL_ERROR,
                    "DeepSeek 返回为空", null);
        }
        String content = resp.choices().get(0).message().content();
        return content == null ? "" : content.trim();
    }

    record Message(String role, String content) {
    }

    record ChatRequest(String model,
                       @JsonProperty("max_tokens") int maxTokens,
                       List<Message> messages) {
    }

    record ChatResponse(List<Choice> choices) {
    }

    record Choice(Message message) {
    }
}

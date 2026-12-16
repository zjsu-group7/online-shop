package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * 商家智能体 chat 请求（迭代 6 阶段 4，邱圣洁）。
 * 协议：POST /api/agent/chat；须携带 API-Version 与 Idempotency-Key 请求头（横切由李婉婷/李宇轩负责）。
 *
 * @param sessionId 会话 id，调用方维护，用于多轮上下文
 * @param question  买家问题文本
 * @param context   可选上下文（商品 id、订单号等），结构由调用方与平台约定
 */
public record AgentChatRequest(
        @JsonProperty("session_id") String sessionId,
        @JsonProperty("question") String question,
        @JsonProperty("context") Map<String, Object> context
) {
}

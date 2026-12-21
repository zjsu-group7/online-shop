package com.group7.shop.dto;

/**
 * agent 协议中的 buyer（补充澄清：Cart/Checkout 统一四字段，均可选）。
 */
public record AgentBuyerRequest(String id, String name, String email, String phone) {
}

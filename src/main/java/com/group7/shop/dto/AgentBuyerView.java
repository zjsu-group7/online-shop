package com.group7.shop.dto;

/**
 * Cart 响应中的 buyer 视图（补充澄清：统一四字段）。
 */
public record AgentBuyerView(String id, String name, String email, String phone) {
}

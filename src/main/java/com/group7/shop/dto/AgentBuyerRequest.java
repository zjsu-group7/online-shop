package com.group7.shop.dto;

/**
 * agent 协议中的 buyer；本期 Cart 只接收 email。
 */
public record AgentBuyerRequest(String email) {
}

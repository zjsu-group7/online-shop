package com.group7.shop.dto;

/**
 * ACP 协议金额汇总项。
 */
public record AgentTotalView(
        String type,
        long amount
) {
    public static AgentTotalView subtotal(long amount) {
        return new AgentTotalView("subtotal", amount);
    }

    public static AgentTotalView total(long amount) {
        return new AgentTotalView("total", amount);
    }
}

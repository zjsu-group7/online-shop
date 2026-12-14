package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * ACP Cart 协议响应（snake_case，不套 Web 的 Result）。
 */
public record AgentCartView(
        String id,
        @JsonProperty("line_items") List<AgentCartLineView> lineItems,
        AgentBuyerView buyer,
        String currency,
        List<AgentTotalView> totals,
        @JsonProperty("continue_url") String continueUrl,
        @JsonProperty("expires_at") String expiresAt
) {
}

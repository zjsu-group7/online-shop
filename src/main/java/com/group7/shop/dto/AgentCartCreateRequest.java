package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * POST /carts 请求体。
 */
public record AgentCartCreateRequest(
        @JsonProperty("line_items") List<AgentCartLineRequest> lineItems,
        AgentBuyerRequest buyer
) {
}

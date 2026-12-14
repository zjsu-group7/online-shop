package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * PUT /carts/{id} 请求体：line_items 全量替换。
 */
public record AgentCartUpdateRequest(
        @JsonProperty("line_items") List<AgentCartLineRequest> lineItems
) {
}

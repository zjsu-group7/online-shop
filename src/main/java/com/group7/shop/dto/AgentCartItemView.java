package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Cart line item 内嵌的 item 视图：价格单位「分」。
 */
public record AgentCartItemView(
        String id,
        String name,
        @JsonProperty("unit_amount") long unitAmount
) {
}

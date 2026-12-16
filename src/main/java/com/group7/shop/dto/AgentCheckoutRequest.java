package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record AgentCheckoutRequest(Buyer buyer, String currency,
        @JsonProperty("line_items") List<Line> lineItems,
        @JsonProperty("cart_id") String cartId) {
    public record Buyer(String id, String email, String name) {}
    public record Line(String id, java.math.BigDecimal quantity) {}
}

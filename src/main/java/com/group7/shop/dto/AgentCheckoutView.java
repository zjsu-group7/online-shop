package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public record AgentCheckoutView(String id, String status, String currency,
        @JsonProperty("line_items") List<Line> lineItems, List<Total> totals,
        List<String> messages, List<Link> links,
        @JsonInclude(JsonInclude.Include.NON_NULL) OrderLink order) {
    public record Line(String id, String name, int quantity,
            @JsonProperty("unit_price") long unitPrice,
            @JsonProperty("line_total") long lineTotal) {}
    public record Total(String label, long amount) {}
    public record Link(String rel, String href) {}
    public record OrderLink(String id,
            @JsonProperty("checkout_session_id") String checkoutSessionId,
            @JsonProperty("permalink_url") String permalinkUrl) {}
}

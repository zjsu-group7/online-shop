package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record AgentCheckoutRequest(Buyer buyer, String currency,
        @JsonProperty("line_items") List<Line> lineItems,
        @JsonProperty("cart_id") String cartId,
        @JsonProperty("shipping_address") ShippingAddress shippingAddress) {
    public record Buyer(String id, String email, String name, String phone) {}
    public record Line(String id, java.math.BigDecimal quantity) {}
    /** 协议补充澄清：complete 请求可选收货地址。 */
    public record ShippingAddress(String recipient, String phone, String address) {}
}

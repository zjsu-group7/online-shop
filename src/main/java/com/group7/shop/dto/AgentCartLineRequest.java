package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Cart 请求行：只接受协议商品 id 与数量，价格服务端权威。
 */
public record AgentCartLineRequest(
        String id,
        Integer quantity
) {
    public int quantityOrOne() {
        return quantity == null ? 1 : quantity;
    }
}

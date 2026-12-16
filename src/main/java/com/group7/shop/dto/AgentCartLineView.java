package com.group7.shop.dto;

import java.util.List;

/**
 * Cart 响应行：id 与 item.id 均为协议商品 id（P-{productId}）。
 */
public record AgentCartLineView(
        String id,
        AgentCartItemView item,
        int quantity,
        List<AgentTotalView> totals
) {
}

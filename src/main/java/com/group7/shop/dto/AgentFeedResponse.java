package com.group7.shop.dto;

import java.util.List;

/**
 * 商品 feed 分页响应（迭代 6 阶段 1，负责人：李宇轩）。
 */
public record AgentFeedResponse(
        int page,
        int size,
        long total,
        List<AgentFeedItem> products
) {
}

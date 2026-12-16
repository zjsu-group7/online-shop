package com.group7.shop.dto;

import java.util.List;

/**
 * 商品 feed 分页响应（迭代 6 阶段 1，负责人：李宇轩）。
 * <p>agent 接口不套 Web 的 {@code {code,message,data}} 包装，直接返回本结构；
 * {@code page} 从 1 开始，{@code size} 默认 50、上限 100（超过上限按 100 截断）。
 *
 * @param page     当前页码
 * @param size     实际返回的每页条数（截断后）
 * @param total    在售商品总数
 * @param products 商品列表
 */
public record AgentFeedResponse(
        int page,
        int size,
        long total,
        List<AgentFeedItem> products
) {
}

package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 商品 feed 单条（迭代 6 阶段 1，负责人：李宇轩）。
 */
public record AgentFeedItem(
        String id,
        String sku,
        String name,
        long price,
        int stock,
        String category,
        String description,
        List<String> images,
        Map<String, Object> attributes,
        @JsonProperty("created_at") String createdAt,
        @JsonProperty("updated_at") String updatedAt
) {
}

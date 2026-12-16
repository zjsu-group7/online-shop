package com.group7.shop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 商品 feed 单条（迭代 6 阶段 1，负责人：李宇轩）。
 * <p>字段与《接口设计》§12.4 一一对应，全部 snake_case；金额单位「分」，商品 id 为 {@code P-{productId}}。
 * 只做命名映射，不做业务判断，构造在 {@code AgentFeedService}。</p>
 *
 * @param id          协议商品 id，{@code "P-" + productId}
 * @param sku         可选 sku，{@code "SKU-" + productId}
 * @param name        商品名称
 * @param price       单价，单位「分」（1 元 = 100 分）
 * @param stock       可售库存 = 库存 − 已锁定
 * @param category    所属二级类别名，商品未挂类别时为 {@code null}
 * @param description 纯文本描述（富文本已去标签），供智能体自然语言检索命中
 * @param images      公网 https 图片地址，无图时为占位图
 * @param attributes  结构化补充属性，如 {@code {"category_id": 2}}
 * @param createdAt   发布时间，ISO-8601 UTC
 * @param updatedAt   最近更新时间（含交易失败恢复），ISO-8601 UTC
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

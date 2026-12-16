package com.group7.shop.common;

import java.util.Optional;

/**
 * agent 协议商品 id 口径（迭代 6 决策 2：本期商品无变体）。
 * <p>协议 id = {@code "P-" + productId}，全局唯一、可反解；sku 可选 = {@code "SKU-" + productId}。
 * Cart 的 {@code line_items[].id} 与 checkout 的 {@code line_items[].id} 一律走本类编解码，
 * 禁止各处手写字符串拼接或 {@code split("-")}，否则一旦有商品 id 含连字符就会解错。</p>
 *
 * @author 李宇轩
 */
public final class AgentProductId {

    private static final String PREFIX = "P-";
    private static final String SKU_PREFIX = "SKU-";

    private AgentProductId() {
    }

    /** productId → {@code "P-1002"}；null 保持 null（id 缺失由调用方按参数错误处理）。 */
    public static String encode(Long productId) {
        return productId == null ? null : PREFIX + productId;
    }

    /** productId → {@code "SKU-1002"}；协议中 sku 可选，仅作展示与对账辅助。 */
    public static String encodeSku(Long productId) {
        return productId == null ? null : SKU_PREFIX + productId;
    }

    /** 宽松反解：非法或不认识的前缀返回 empty，由调用方决定报什么错。 */
    public static Optional<Long> tryDecode(String agentId) {
        if (agentId == null) {
            return Optional.empty();
        }
        String value = agentId.trim();
        if (value.length() <= PREFIX.length()
                || !value.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            return Optional.empty();
        }
        try {
            long id = Long.parseLong(value.substring(PREFIX.length()));
            return id > 0 ? Optional.of(id) : Optional.empty();
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
    }

    /**
     * 严格反解：非法 id 统一报 {@code PRODUCT_NOT_FOUND}，{@code param} 指向出错字段
     * （如 {@code line_items[0].id}），便于平台智能体定位并自行修正。
     */
    public static Long decode(String agentId, String param) {
        return tryDecode(agentId).orElseThrow(() -> new AgentBusinessException(
                AgentErrorCode.PRODUCT_NOT_FOUND, "商品 id 不存在：" + agentId, param));
    }
}

package com.group7.shop.common;

import java.util.Optional;

/**
 * agent 协议商品 id 口径（迭代 6 决策：本期商品无变体）。
 * 协议 id = "P-" + productId；sku 可选 = "SKU-" + productId。
 */
public final class AgentProductId {

    private static final String PREFIX = "P-";
    private static final String SKU_PREFIX = "SKU-";

    private AgentProductId() {
    }

    /** productId → "P-1002"；null 保持 null。 */
    public static String encode(Long productId) {
        return productId == null ? null : PREFIX + productId;
    }

    /** productId → "SKU-1002"；协议中 sku 可选。 */
    public static String encodeSku(Long productId) {
        return productId == null ? null : SKU_PREFIX + productId;
    }

    /** 宽松反解：非法或不认识的前缀返回 empty。 */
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

    /** 严格反解：非法 id 统一报 PRODUCT_NOT_FOUND。 */
    public static Long decode(String agentId, String param) {
        return tryDecode(agentId).orElseThrow(() -> new AgentBusinessException(
                AgentErrorCode.PRODUCT_NOT_FOUND,
                "商品 id 不存在：" + agentId,
                param));
    }
}

package com.group7.shop.entity;

/**
 * 售后类型 / 结果（挑战需求 C）。
 * 退款可独立发生（原路退回，不要求退回商品）；退货退回商品后可选退款或换货；换货退旧发新。
 */
public enum AfterSaleType {
    /** 退款（仅退款，原路退回）。 */
    REFUND,
    /** 退货（退回商品后可选退款或换货）。 */
    RETURN,
    /** 换货（退旧发新）。 */
    EXCHANGE
}

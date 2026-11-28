package com.group7.shop.entity;

/**
 * 支付状态（挑战需求 C）。
 * 模拟支付：支付成功即记录一条 SUCCESS；退款后置 REFUNDED。
 */
public enum PaymentStatus {
    /** 支付成功。 */
    SUCCESS,
    /** 已退款（原路退回）。 */
    REFUNDED
}

package com.group7.shop.entity;

/**
 * 售后状态（挑战需求 C）。
 * 售后为线下协商：客户提交 → 商家线下协商 → 商家标记结果，系统无复杂售后状态机。
 */
public enum AfterSaleStatus {
    /** 待处理。 */
    PENDING,
    /** 已处理（商家已标记结果）。 */
    RESOLVED,
    /** 已撤销（买家在商家未处理前撤销）。 */
    CANCELLED
}

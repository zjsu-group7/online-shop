package com.group7.shop.entity;

/**
 * 物流状态（挑战需求 C）。
 * 轨迹为 mock 生成，按此顺序推进。
 */
public enum LogisticsStatus {
    /** 待揽收。 */
    PICKUP,
    /** 运输中。 */
    IN_TRANSIT,
    /** 派送中。 */
    DELIVERING,
    /** 已签收。 */
    SIGNED
}

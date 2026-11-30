package com.group7.shop.dto;

import java.time.Instant;
import java.util.List;

/**
 * 物流查询视图（挑战需求 C.2，华天遥负责；契约见《接口设计》11.5）。
 *
 * <p>轨迹为按发货时间 mock 生成（待揽收 → 运输中 → 派送中 → 已签收），
 * 只包含已经到达的节点——时间没到的节点不出现在轨迹里，前端按 {@code status} 高亮当前节点。
 *
 * @param carrier     物流商编码（SF/YTO/ZTO）
 * @param carrierText 物流商中文名（顺丰/圆通/中通），口径取自 {@code LogisticsCatalog}
 * @param status      当前物流状态编码（PICKUP/IN_TRANSIT/DELIVERING/SIGNED）
 */
public record LogisticsView(
        String orderNo,
        String carrier,
        String carrierText,
        String trackingNo,
        String status,
        List<Trace> traces
) {

    /**
     * 单条物流轨迹。
     *
     * @param statusText  状态中文文案（待揽收 / 运输中 / 派送中 / 已签收）
     * @param time        该节点发生的 mock 时间
     * @param description 轨迹描述文案
     */
    public record Trace(
            String status,
            String statusText,
            Instant time,
            String description
    ) {
    }
}

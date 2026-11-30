package com.group7.shop.service;

import com.group7.shop.common.BusinessException;
import com.group7.shop.entity.Carrier;
import com.group7.shop.entity.LogisticsStatus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物流商与物流状态的中文口径（挑战需求 C，李宇轩负责；发货与查询共用）。
 *
 * <p>为什么单独一个类：物流商编码（{@code SF/YTO/ZTO}）与物流状态编码
 * （{@code PICKUP/IN_TRANSIT/DELIVERING/SIGNED}）同时被卖家发货（本域）和买家查询
 * （华天遥的物流域）使用。若两边各写一份中文映射，很容易出现「发货页显示顺丰、
 * 物流页显示 SF」的口径分裂，因此把「编码 ↔ 中文」收敛到一处，双方都从这里取。
 *
 * <p>本类只做展示口径，不做状态推进：物流状态由发货时置为「待揽收」，
 * 后续轨迹由物流域按 mock 规则推进。
 */
public final class LogisticsCatalog {

    /** 物流商：编码 → 中文名，顺序即前端下拉框顺序（顺丰 / 圆通 / 中通）。 */
    private static final Map<Carrier, String> CARRIER_LABELS = new LinkedHashMap<>();

    /** 物流状态：编码 → 中文名，顺序即轨迹推进顺序。 */
    private static final Map<LogisticsStatus, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        CARRIER_LABELS.put(Carrier.SF, "顺丰");
        CARRIER_LABELS.put(Carrier.YTO, "圆通");
        CARRIER_LABELS.put(Carrier.ZTO, "中通");

        STATUS_LABELS.put(LogisticsStatus.PICKUP, "待揽收");
        STATUS_LABELS.put(LogisticsStatus.IN_TRANSIT, "运输中");
        STATUS_LABELS.put(LogisticsStatus.DELIVERING, "派送中");
        STATUS_LABELS.put(LogisticsStatus.SIGNED, "已签收");
    }

    private LogisticsCatalog() {
    }

    /** 全部物流商编码，前端下拉框取值。 */
    public static List<String> carrierCodes() {
        return CARRIER_LABELS.keySet().stream().map(Enum::name).toList();
    }

    /** 物流商中文名的可选项文案，用于错误提示。 */
    public static String carrierHint() {
        return CARRIER_LABELS.entrySet().stream()
                .map(entry -> entry.getKey().name() + "（" + entry.getValue() + "）")
                .reduce((left, right) -> left + " / " + right)
                .orElse("");
    }

    /**
     * 解析物流商编码，忽略大小写与首尾空格。
     *
     * @param raw 请求里的物流商编码
     * @return 枚举值
     * @throws BusinessException 400：为空或不在白名单内（提示里带全部可选项，便于前端纠正）
     */
    public static Carrier parseCarrier(String raw) {
        if (raw == null || raw.isBlank()) {
            throw BusinessException.badRequest("请选择物流商，可选：" + carrierHint());
        }
        String normalized = raw.trim().toUpperCase();
        for (Carrier carrier : Carrier.values()) {
            if (carrier.name().equals(normalized)) {
                return carrier;
            }
        }
        throw BusinessException.badRequest("物流商取值不合法，可选：" + carrierHint());
    }

    /** 物流商中文名；未知编码原样返回，避免前端出现空白。 */
    public static String carrierLabel(Carrier carrier) {
        return carrier == null ? null : CARRIER_LABELS.getOrDefault(carrier, carrier.name());
    }

    /** 物流状态中文名；未知编码原样返回，避免前端出现空白。 */
    public static String statusLabel(LogisticsStatus status) {
        return status == null ? null : STATUS_LABELS.getOrDefault(status, status.name());
    }
}

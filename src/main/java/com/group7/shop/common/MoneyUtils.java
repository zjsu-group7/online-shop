package com.group7.shop.common;

import java.math.BigDecimal;

/**
 * 金额单位换算（李婉婷负责，Agent+ 升级）。
 * 内部存储为「元」（BigDecimal，precision 10, scale 2），agent 接口一律「分」（整数）。
 */
public final class MoneyUtils {

    private MoneyUtils() {
    }

    /** 元 → 分（精确无舍入；null 按 0）。价格均为 2 位小数，movePointRight 不会丢精度。 */
    public static long yuanToFen(BigDecimal yuan) {
        if (yuan == null) {
            return 0L;
        }
        return yuan.movePointRight(2).longValueExact();
    }

    /** 分 → 元（保留 2 位小数）。 */
    public static BigDecimal fenToYuan(long fen) {
        return BigDecimal.valueOf(fen, 2);
    }
}

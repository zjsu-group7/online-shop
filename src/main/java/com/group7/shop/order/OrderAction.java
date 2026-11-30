package com.group7.shop.order;

/**
 * 卖家推进订单状态的动作（挑战需求 B.1.1，李宇轩负责的卖家后台口径）。
 *
 * <p>迭代 5（挑战需求 C）起，卖家可用的推进动作缩减为 {@code CONFIRM / PACK}：
 * 「开始发货」必须填运单号与物流商，走专用发货接口 {@code POST /api/seller/orders/{orderNo}/ship}；
 * 「交易完成」改由买家确认收货触发。{@link #SHIP} / {@link #COMPLETE} 仅为兼容旧前端与
 * 旧调用而保留枚举值，卖家后台的 {@code advance} 入口会在边界处拒绝并提示正确入口，
 * 订单核心域也会拒绝经由 {@code advance} 的这两种推进。
 *
 * <p>取消是独立入口（{@code POST .../cancel}），因为取消允许在任意未完成状态发生，
 * 语义不是「下一状态」。
 *
 * <p>状态取值（由订单核心域持有，本层只做展示）：
 * {@code SUBMITTED/UNPAID}（客户下单 / 待支付）→ {@code PAID}（已支付）→ {@code CONFIRMED}（商家确认）
 * → {@code PACKED}（备货完成）→ {@code SHIPPED}（开始发货）→ {@code COMPLETED}（交易完成），
 * 另有终态 {@code CANCELLED}。
 *
 * <p>动作与目标状态的映射、以及「当前状态能否接受该动作」由订单核心域判定，
 * 非法推进一律抛 409；本枚举只负责把 HTTP 上的字符串安全地转成动作，多余取值返回空。
 */
public enum OrderAction {

    /** 商家确认（PAID → CONFIRMED）。 */
    CONFIRM("商家确认"),
    /** 备货完成（CONFIRMED → PACKED）。 */
    PACK("备货完成"),
    /**
     * 开始发货（PACKED → SHIPPED）。
     *
     * @deprecated 迭代 5 起改用 {@code POST /api/seller/orders/{orderNo}/ship}（需填运单号与物流商），
     *             经 {@code advance} 提交会被拒绝。
     */
    @Deprecated(since = "迭代5")
    SHIP("开始发货"),
    /**
     * 交易完成（SHIPPED → COMPLETED）。
     *
     * @deprecated 迭代 5 起交易完成由买家「确认收货」触发，卖家端不再有此动作。
     */
    @Deprecated(since = "迭代5")
    COMPLETE("交易完成");

    private final String label;

    OrderAction(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 忽略大小写解析动作码；未知取值返回 {@code null}（由调用方转 400）。 */
    public static OrderAction parse(String code) {
        if (code == null) {
            return null;
        }
        String normalized = code.trim();
        for (OrderAction action : values()) {
            if (action.name().equalsIgnoreCase(normalized)) {
                return action;
            }
        }
        return null;
    }
}

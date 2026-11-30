package com.group7.shop.dto;

import com.group7.shop.entity.AfterSaleStatus;
import com.group7.shop.entity.AfterSaleType;

import java.time.Instant;
import java.util.List;

/**
 * 售后申请视图（挑战需求 C.3，李宇轩负责卖家侧、华天遥负责买家侧；字段两边共用）。
 *
 * <p>契约见《接口设计》11.6：卖家列表与买家列表返回同一形状，前端只写一套渲染。
 *
 * <p>字段说明：
 * <ul>
 *   <li>{@code orderNo} 对外暴露订单号而非自增 id，便于前端直接跳订单页；</li>
 *   <li>{@code orderItemId} 标明售后针对的是订单里的哪一件商品（按单品发起）；</li>
 *   <li>{@code type} 为申请时选择的售后类型，{@code result} 为商家标记的处理结果
 *       （仅 {@code RESOLVED} 时有值，否则为 {@code null}）；</li>
 *   <li>{@code images} 为图片地址数组，库里按逗号分隔存储，出参已拆成数组。</li>
 * </ul>
 *
 * @param status PENDING（待处理）/ RESOLVED（已处理）/ CANCELLED（已撤销）
 * @param result REFUND（退款）/ RETURN（退货）/ EXCHANGE（换货）；未处理时为 {@code null}
 */
public record AfterSaleView(
        Long id,
        String orderNo,
        Long orderItemId,
        Long productId,
        String productName,
        AfterSaleType type,
        String title,
        String description,
        List<String> images,
        AfterSaleStatus status,
        AfterSaleType result,
        Instant createdAt
) {
}

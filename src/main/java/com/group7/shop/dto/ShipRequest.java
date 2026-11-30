package com.group7.shop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 卖家发货入参（挑战需求 C.2，李宇轩负责；契约见《接口设计》11.7）。
 *
 * <p>整单发货：一次填一个运单号、选一个物流商，不支持部分发货 / 拆单。
 * 两个字段都由后端把关，不依赖前端下拉框的约束：
 * <ul>
 *   <li>{@code carrier}：只接受 {@code SF}（顺丰）/ {@code YTO}（圆通）/ {@code ZTO}（中通），
 *       大小写不敏感，其他取值 400；</li>
 *   <li>{@code trackingNo}：快递单号，6～32 位字母、数字或连字符（真实单号常见为纯数字或
 *       「SF」前缀 + 数字），去掉首尾空格后校验；空值由 {@code @NotBlank} 拦成 400。</li>
 * </ul>
 *
 * @param carrier    物流商编码：SF / YTO / ZTO
 * @param trackingNo 运单号
 */
public record ShipRequest(
        @NotBlank(message = "请选择物流商")
        String carrier,

        @NotBlank(message = "运单号必填")
        @Pattern(regexp = "^[A-Za-z0-9-]{6,32}$", message = "运单号为 6～32 位字母、数字或连字符")
        String trackingNo
) {
}

package com.group7.shop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新增 / 修改收货地址请求（挑战需求 C.2，华天遥负责；契约见《接口设计》11.4）。
 *
 * <p>PUT 与 POST 共用本请求体（契约：PUT 请求体「同 POST」）。{@code isDefault} 选填：
 * 新增时缺省为 false（但客户的第一个地址自动成为默认，保证下单「缺省用默认地址」始终可用）；
 * 修改时缺省表示「保持原值不变」，避免前端回传遗漏把默认地址悄悄抹掉。
 *
 * @param isDefault 是否设为默认地址；设为 true 后旧默认自动失效（服务层保证唯一）
 */
public record AddressSaveRequest(
        @NotBlank(message = "收货人姓名必填")
        @Size(max = 50, message = "收货人姓名最长 50 字")
        String recipientName,

        @NotBlank(message = "联系电话必填")
        @Size(max = 20, message = "联系电话最长 20 位")
        String phone,

        @NotBlank(message = "省份必填")
        @Size(max = 50, message = "省份最长 50 字")
        String province,

        @NotBlank(message = "城市必填")
        @Size(max = 50, message = "城市最长 50 字")
        String city,

        @NotBlank(message = "区/县必填")
        @Size(max = 50, message = "区/县最长 50 字")
        String district,

        @NotBlank(message = "详细地址必填")
        @Size(max = 200, message = "详细地址最长 200 字")
        String detail,

        Boolean isDefault
) {
}

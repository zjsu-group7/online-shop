package com.group7.shop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 卖家标记售后处理结果的入参（挑战需求 C.3，李宇轩负责；契约见《接口设计》11.6）。
 *
 * <p>为什么用字符串而不是直接绑定枚举：枚举绑定失败会被 Spring 统一转成
 * 「请求体缺失或格式不正确」，前端拿不到「该填什么」；这里手工解析，非法取值返回
 * 400 + 可选值清单，前端可直接展示。
 *
 * @param result REFUND（退款，原路退回）/ RETURN（退货，回补库存）/ EXCHANGE（换货，退旧发新），
 *               大小写不敏感
 */
public record AfterSaleResolveRequest(
        @NotBlank(message = "请选择处理结果")
        @Size(max = 20, message = "处理结果不合法")
        String result
) {
}

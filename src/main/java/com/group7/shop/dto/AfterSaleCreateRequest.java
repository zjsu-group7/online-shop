package com.group7.shop.dto;

import com.group7.shop.entity.AfterSaleType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 买家发起售后申请请求（挑战需求 C.3，华天遥负责；契约见《接口设计》11.6）。
 *
 * <p>按单品发起：{@code orderItemId} 指向订单里的一件商品，一个订单多商品可分别发起。
 * 标题、描述必填；图片选填，≤5 张、JPG/PNG、单张 ≤5MB（校验在服务层，
 * 因为「≤5MB」需要对 data URI 解码后才能判断，注解做不了）。
 *
 * @param type 售后类型：REFUND（退款）/ RETURN（退货）/ EXCHANGE（换货）
 */
public record AfterSaleCreateRequest(
        @NotNull(message = "订单商品项必填")
        Long orderItemId,

        @NotNull(message = "请选择售后类型，可选：REFUND（退款）/ RETURN（退货）/ EXCHANGE（换货）")
        AfterSaleType type,

        @NotBlank(message = "售后标题必填")
        @Size(max = 100, message = "售后标题最长 100 字")
        String title,

        @NotBlank(message = "售后描述必填")
        @Size(max = 2000, message = "售后描述最长 2000 字")
        String description,

        List<String> images
) {
}

package com.group7.shop.controller;

import com.group7.shop.common.Result;
import com.group7.shop.config.CustomerAuthInterceptor;
import com.group7.shop.dto.AfterSaleCreateRequest;
import com.group7.shop.dto.AfterSaleListView;
import com.group7.shop.dto.AfterSaleView;
import com.group7.shop.entity.Customer;
import com.group7.shop.service.BuyerAfterSaleService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 买家侧售后申请接口（挑战需求 C.3，华天遥负责；契约见《接口设计》11.6）。
 *
 * <pre>
 * POST /api/customer/after-sales             发起售后（按单品）
 * GET  /api/customer/after-sales             我的售后列表（新建在前）
 * GET  /api/customer/after-sales/{id}        售后详情
 * POST /api/customer/after-sales/{id}/cancel 撤销（商家未处理前）
 * </pre>
 *
 * <p>路径在 /api/customer/** 拦截范围内；归属校验在 BuyerAfterSaleService 内完成。
 * 卖家侧的列表与处理见 SellerAfterSaleController（李宇轩），两边共用 AfterSaleView 形状。
 */
@RestController
@RequestMapping("/api/customer/after-sales")
public class BuyerAfterSaleController {

    private final BuyerAfterSaleService buyerAfterSaleService;

    public BuyerAfterSaleController(BuyerAfterSaleService buyerAfterSaleService) {
        this.buyerAfterSaleService = buyerAfterSaleService;
    }

    /** 发起售后：标题描述必填，图片 ≤5 张、JPG/PNG、单张 ≤5MB。 */
    @PostMapping
    public Result<AfterSaleView> create(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
            @Valid @RequestBody AfterSaleCreateRequest request) {
        return Result.success("售后申请已提交", buyerAfterSaleService.create(customer, request));
    }

    /** 我的售后申请列表（契约：{ items: AfterSaleView[] }）。 */
    @GetMapping
    public Result<AfterSaleListView> list(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer) {
        return Result.success(new AfterSaleListView(buyerAfterSaleService.list(customer.getId())));
    }

    /** 售后详情（仅本人）。 */
    @GetMapping("/{id}")
    public Result<AfterSaleView> detail(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
            @PathVariable Long id) {
        return Result.success(buyerAfterSaleService.detail(customer, id));
    }

    /** 撤销申请：仅「待处理」可撤销，已处理 / 已撤销 → 400。 */
    @PostMapping("/{id}/cancel")
    public Result<AfterSaleView> cancel(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
            @PathVariable Long id) {
        return Result.success("售后申请已撤销", buyerAfterSaleService.cancel(customer, id));
    }
}
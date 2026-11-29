package com.group7.shop.controller;

import com.group7.shop.common.Result;
import com.group7.shop.config.CustomerAuthInterceptor;
import com.group7.shop.dto.LogisticsView;
import com.group7.shop.entity.Customer;
import com.group7.shop.service.LogisticsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

/**
 * 物流查询接口（挑战需求 C.2，华天遥负责；契约见《接口设计》11.5）。
 *
 * <pre>
 * GET /api/orders/{orderNo}/logistics   查询物流轨迹（买家本人订单）
 * </pre>
 *
 * <p>路径在 /api/orders/** 拦截范围内；订单归属与「尚未发货」校验在 LogisticsService 内完成。
 * 轨迹为按发货时间 mock 生成（待揽收 → 运输中 → 派送中 → 已签收），规则见 LogisticsService。
 */
@RestController
public class LogisticsController {

    private final LogisticsService logisticsService;

    public LogisticsController(LogisticsService logisticsService) {
        this.logisticsService = logisticsService;
    }

    /** 查询物流轨迹；未发货（无物流记录）→ 404「订单尚未发货」。 */
    @GetMapping("/api/orders/{orderNo}/logistics")
    public Result<LogisticsView> query(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
            @PathVariable String orderNo) {
        return Result.success(logisticsService.query(customer, orderNo));
    }
}
package com.group7.shop.controller;

import com.group7.shop.common.Result;
import com.group7.shop.dto.OrderActionRequest;
import com.group7.shop.dto.OrderCancelRequest;
import com.group7.shop.dto.OrderView;
import com.group7.shop.dto.PageResult;
import com.group7.shop.dto.ShipRequest;
import com.group7.shop.service.SellerOrderService;
import com.group7.shop.service.SellerShipmentService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 卖家后台订单管理（李宇轩负责，挑战需求 B.1.1 → B.1.3，C.2 新增发货）。
 *
 * <pre>
 * GET  /api/seller/orders                    订单列表（status 过滤 + 分页，下单时间倒序）
 * POST /api/seller/orders/{orderNo}/advance   状态推进（确认 / 备货）
 * POST /api/seller/orders/{orderNo}/ship      发货（填运单号 + 选物流商）→ 开始发货
 * POST /api/seller/orders/{orderNo}/cancel    卖家取消（交易完成前）
 * </pre>
 *
 * 四条接口都被 {@code SellerAuthInterceptor} 覆盖（/api/seller/**），本类不解析 token。
 * 前端「订单管理」页签的按钮显隐直接读响应里的 {@code allowedActions}，不再自行判断状态：
 * {@code CONFIRM / PACK} 走 {@code /advance}，{@code SHIP} 弹出「运单号 + 物流商」后走 {@code /ship}，
 * 交易完成（{@code COMPLETE}）已改为买家确认收货，卖家端不再有此按钮。
 */
@RestController
@RequestMapping("/api/seller/orders")
public class SellerOrderController {

    private final SellerOrderService sellerOrderService;
    private final SellerShipmentService sellerShipmentService;

    public SellerOrderController(SellerOrderService sellerOrderService,
                                 SellerShipmentService sellerShipmentService) {
        this.sellerOrderService = sellerOrderService;
        this.sellerShipmentService = sellerShipmentService;
    }

    /** 订单列表：status 选填（PENDING/CONFIRMED/PACKED/SHIPPED/COMPLETED/CANCELLED），page 从 1 开始。 */
    @GetMapping
    public Result<PageResult<OrderView>> list(@RequestParam(required = false) String status,
                                              @RequestParam(required = false) Integer page,
                                              @RequestParam(required = false) Integer size) {
        return Result.success(sellerOrderService.list(status, page, size));
    }

    /** 推进状态（确认 / 备货）；发货走 {@link #ship}，交易完成由买家确认收货。 */
    @PostMapping("/{orderNo}/advance")
    public Result<OrderView> advance(@PathVariable String orderNo,
                                     @Valid @RequestBody OrderActionRequest request) {
        return Result.success("订单状态已更新", sellerOrderService.advance(orderNo, request));
    }

    /**
     * 发货：填运单号 + 选物流商（SF 顺丰 / YTO 圆通 / ZTO 中通），订单转「开始发货」并生成物流记录。
     * 仅「备货完成」可发货，其余状态 400。
     */
    @PostMapping("/{orderNo}/ship")
    public Result<OrderView> ship(@PathVariable String orderNo,
                                  @Valid @RequestBody ShipRequest request) {
        return Result.success("订单已发货", sellerShipmentService.ship(orderNo, request));
    }

    /** 卖家取消；请求体可省，省略时原因记为「卖家取消」。 */
    @PostMapping("/{orderNo}/cancel")
    public Result<OrderView> cancel(@PathVariable String orderNo,
                                    @RequestBody(required = false) @Valid OrderCancelRequest request) {
        return Result.success("订单已取消", sellerOrderService.cancel(orderNo, request));
    }
}

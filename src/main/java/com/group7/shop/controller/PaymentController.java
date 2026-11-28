package com.group7.shop.controller;

import com.group7.shop.common.Result;
import com.group7.shop.config.CustomerAuthInterceptor;
import com.group7.shop.dto.OrderView;
import com.group7.shop.dto.PaymentRequest;
import com.group7.shop.dto.PaymentResult;
import com.group7.shop.dto.PaymentView;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.Payment;
import com.group7.shop.order.OrderGatewayAdapter;
import com.group7.shop.order.OrderViewNormalizer;
import com.group7.shop.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
public class PaymentController {
    private final OrderService orders;
    private final OrderGatewayAdapter gateway;

    public PaymentController(OrderService orders, OrderGatewayAdapter gateway) {
        this.orders = orders;
        this.gateway = gateway;
    }

    @PostMapping("/{orderNo}/pay")
    public Result<PaymentResult> pay(@RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
                                     @PathVariable String orderNo,
                                     @Valid @RequestBody PaymentRequest request) {
        Payment payment = orders.pay(customer.getId(), orderNo, request.channel());
        OrderView order = OrderViewNormalizer.normalize(gateway.buyerOrder(customer.getId(), orderNo));
        PaymentView view = new PaymentView(payment.getId(), orderNo, payment.getChannel(),
                payment.getAmount(), payment.getStatus(), payment.getPaidAt());
        return Result.success(new PaymentResult(order, view));
    }

    @PostMapping("/{orderNo}/confirm-receipt")
    public Result<OrderView> confirmReceipt(@RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
                                            @PathVariable String orderNo) {
        orders.confirmReceipt(customer.getId(), orderNo);
        return Result.success(OrderViewNormalizer.normalize(gateway.buyerOrder(customer.getId(), orderNo)));
    }
}

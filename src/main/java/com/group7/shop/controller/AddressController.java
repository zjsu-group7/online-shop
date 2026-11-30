package com.group7.shop.controller;

import com.group7.shop.common.Result;
import com.group7.shop.config.CustomerAuthInterceptor;
import com.group7.shop.dto.AddressSaveRequest;
import com.group7.shop.dto.AddressListView;
import com.group7.shop.dto.AddressView;
import com.group7.shop.entity.Customer;
import com.group7.shop.service.AddressService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 收货地址接口（挑战需求 C.2，华天遥负责；契约见《接口设计》11.4）。
 * 路径在 /api/customer/** 拦截范围内，登录态由拦截器保证；
 * 归属校验与默认地址唯一性在 AddressService 内完成。
 */
@RestController
@RequestMapping("/api/customer/addresses")
public class AddressController {

    private final AddressService addressService;

    public AddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    /** 地址列表：默认在前（契约：{ items: AddressView[] }）。 */
    @GetMapping
    public Result<AddressListView> list(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer) {
        return Result.success(new AddressListView(addressService.list(customer.getId())));
    }

    /** 新增地址；客户首个地址自动成为默认。 */
    @PostMapping
    public Result<AddressView> create(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
            @Valid @RequestBody AddressSaveRequest request) {
        return Result.success("地址已保存", addressService.create(customer, request));
    }

    /** 修改地址（全量替换）。 */
    @PutMapping("/{id}")
    public Result<AddressView> update(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
            @PathVariable Long id,
            @Valid @RequestBody AddressSaveRequest request) {
        return Result.success("地址已更新", addressService.update(customer, id, request));
    }

    /** 删除地址（仅本人）。 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
            @PathVariable Long id) {
        addressService.delete(customer, id);
        return Result.success("地址已删除", null);
    }

    /** 设为默认地址：旧默认自动失效。 */
    @PutMapping("/{id}/default")
    public Result<AddressView> setDefault(
            @RequestAttribute(CustomerAuthInterceptor.ATTRIBUTE) Customer customer,
            @PathVariable Long id) {
        return Result.success("默认地址已更新", addressService.setDefault(customer, id));
    }
}
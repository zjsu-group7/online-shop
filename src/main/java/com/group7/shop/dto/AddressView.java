package com.group7.shop.dto;

import com.group7.shop.entity.ShippingAddress;

/**
 * 收货地址视图（挑战需求 C.2，华天遥负责；契约见《接口设计》11.4）。
 *
 * @param isDefault 是否默认地址（库内字段为 defaultFlag，对外按契约暴露 isDefault）
 */
public record AddressView(
        Long id,
        String recipientName,
        String phone,
        String province,
        String city,
        String district,
        String detail,
        boolean isDefault
) {
    public static AddressView from(ShippingAddress address) {
        return new AddressView(
                address.getId(),
                address.getRecipientName(),
                address.getPhone(),
                address.getProvince(),
                address.getCity(),
                address.getDistrict(),
                address.getDetail(),
                Boolean.TRUE.equals(address.getDefaultFlag())
        );
    }
}

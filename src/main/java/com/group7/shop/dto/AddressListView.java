package com.group7.shop.dto;

import java.util.List;

/**
 * 收货地址列表视图（契约 11.4：GET 返回 { items: AddressView[] }，默认地址在前）。
 */
public record AddressListView(List<AddressView> items) {
}
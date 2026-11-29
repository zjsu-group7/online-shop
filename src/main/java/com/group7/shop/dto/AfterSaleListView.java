package com.group7.shop.dto;

import java.util.List;

/**
 * 售后申请列表视图（契约 11.6：买家 GET 返回 { items: AfterSaleView[] }，新建在前）。
 */
public record AfterSaleListView(List<AfterSaleView> items) {
}
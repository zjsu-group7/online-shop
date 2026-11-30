package com.group7.shop.service;

import com.group7.shop.dto.AfterSaleView;
import com.group7.shop.entity.AfterSale;
import com.group7.shop.entity.Order;
import com.group7.shop.repository.OrderRepository;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 售后申请 → {@link AfterSaleView} 的装配（挑战需求 C.3，李宇轩负责；买卖两侧共用）。
 *
 * <p>售后表只存 {@code order_id}，对外却要暴露订单号（前端跳订单页、用户核对都用订单号），
 * 因此装配时需要回查订单。列表接口一次性把涉及的订单捞出来做成 Map，避免逐条查询（N+1）。
 *
 * <p>买家侧（华天遥）与卖家侧共用本类，保证两边返回的字段含义完全一致。
 */
@Component
public class AfterSaleViewAssembler {

    private final OrderRepository orders;

    public AfterSaleViewAssembler(OrderRepository orders) {
        this.orders = orders;
    }

    /** 单条装配；售后记录必须已持久化。 */
    public AfterSaleView toView(AfterSale afterSale) {
        Order order = orders.findById(afterSale.getOrderId()).orElse(null);
        return build(afterSale, order);
    }

    /** 批量装配：一次回查涉及的订单，返回顺序与入参一致。 */
    public List<AfterSaleView> toViews(Collection<AfterSale> afterSales) {
        if (afterSales == null || afterSales.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = afterSales.stream().map(AfterSale::getOrderId).distinct().toList();
        Map<Long, Order> orderById = orders.findAllById(orderIds).stream()
                .collect(Collectors.toMap(Order::getId, Function.identity()));
        return afterSales.stream().map(record -> build(record, orderById.get(record.getOrderId()))).toList();
    }

    private AfterSaleView build(AfterSale afterSale, Order order) {
        return new AfterSaleView(
                afterSale.getId(),
                order == null ? null : order.getOrderNo(),
                afterSale.getOrderItemId(),
                afterSale.getProductId(),
                afterSale.getProductName(),
                afterSale.getType(),
                afterSale.getTitle(),
                afterSale.getDescription(),
                splitImages(afterSale.getImages()),
                afterSale.getStatus(),
                afterSale.getResult(),
                afterSale.getCreatedAt()
        );
    }

    /** 库里按逗号分隔存图片地址，出参拆成数组；空值返回空列表而不是 null，前端少一处判空。 */
    private static List<String> splitImages(String images) {
        if (images == null || images.isBlank()) {
            return List.of();
        }
        return Arrays.stream(images.split(","))
                .map(String::trim)
                .filter(url -> !url.isEmpty())
                .toList();
    }
}

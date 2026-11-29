package com.group7.shop.service;

import com.group7.shop.common.BusinessException;
import com.group7.shop.dto.OrderView;
import com.group7.shop.dto.ShipRequest;
import com.group7.shop.entity.Carrier;
import com.group7.shop.entity.Order;
import com.group7.shop.entity.OrderStatus;
import com.group7.shop.entity.Shipment;
import com.group7.shop.order.OrderGatewayAdapter;
import com.group7.shop.order.OrderStatusCodes;
import com.group7.shop.order.OrderViewNormalizer;
import com.group7.shop.repository.OrderRepository;
import com.group7.shop.repository.ShipmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 卖家发货（挑战需求 C.2，李宇轩负责；契约见《接口设计》11.7）。
 *
 * <p>一件事：把「备货完成」的订单推进到「开始发货」，同时落一条物流记录
 * （物流商 + 运单号，初始状态「待揽收」），供买家侧查询物流使用。
 *
 * <p><b>职责边界</b>：
 * <ul>
 *   <li>状态推进仍由订单核心域（周琳皓）的 {@code OrderService.advanceBySeller} 执行，
 *       本类只在推进成功后补写「运单号 / 物流商」两个发货字段——状态机的唯一定义处依旧只有一处；</li>
 *   <li>本层先做一次状态预检，是为了按契约 11.8 返回 <b>400 + 可读原因</b>
 *       （「仅备货完成的订单可发货」）。并发下若校验后状态被改，订单域仍会兜底拒绝；</li>
 *   <li>物流轨迹（待揽收 → 运输中 → 派送中 → 已签收）由物流域（华天遥）按发货时间 mock 生成，
 *       本类只负责生成「有这条物流记录」这件事，不伪造轨迹。</li>
 * </ul>
 *
 * <p>卖家身份由 {@code SellerAuthInterceptor} 在进入 Controller 前校验；系统只有唯一卖家账号，
 * 因而不做「订单归属卖家」的过滤。
 */
@Service
public class SellerShipmentService {

    private static final Logger log = LoggerFactory.getLogger(SellerShipmentService.class);

    private final OrderRepository orders;
    private final ShipmentRepository shipments;
    private final OrderService orderService;
    private final OrderGatewayAdapter gateway;

    public SellerShipmentService(OrderRepository orders, ShipmentRepository shipments,
                                 OrderService orderService, OrderGatewayAdapter gateway) {
        this.orders = orders;
        this.shipments = shipments;
        this.orderService = orderService;
        this.gateway = gateway;
    }

    /**
     * 发货：填运单号 + 选物流商，订单转「开始发货」。
     *
     * @param orderNo 订单号
     * @param request 物流商与运单号
     * @return 发货后的订单富视图（状态 SHIPPED）
     * @throws BusinessException 404 订单不存在；400 参数非法 / 订单不在「备货完成」
     */
    @Transactional
    public OrderView ship(String orderNo, ShipRequest request) {
        String safeOrderNo = OrderViewNormalizer.requireOrderNo(orderNo);
        if (request == null) {
            throw BusinessException.badRequest("请填写物流商与运单号");
        }
        Carrier carrier = LogisticsCatalog.parseCarrier(request.carrier());
        String trackingNo = normalizeTrackingNo(request.trackingNo());

        // 预检：给出 400 + 具体原因（契约 11.8）；状态机最终仍由订单域把关。
        OrderView current = OrderViewNormalizer.normalize(gateway.sellerOrder(safeOrderNo));
        requireShippable(current);

        Order order = orders.findByOrderNo(safeOrderNo)
                .orElseThrow(() -> BusinessException.notFound("订单不存在"));
        if (shipments.findByOrderId(order.getId()).isPresent()) {
            throw BusinessException.badRequest("该订单已有物流记录，请勿重复发货");
        }

        // 状态推进交给订单核心域（单向、不可跳级）；失败时由订单域抛状态冲突。
        orderService.advanceBySeller(order.getId(), OrderStatus.SHIPPED);

        Order shipped = orders.findById(order.getId())
                .orElseThrow(() -> BusinessException.notFound("订单不存在"));
        shipped.setCarrier(carrier);
        shipped.setTrackingNo(trackingNo);
        shipments.save(new Shipment(order.getId(), carrier, trackingNo));

        log.info("卖家发货：订单 {}，物流商 {}（{}），运单号 {}",
                safeOrderNo, carrier, LogisticsCatalog.carrierLabel(carrier), trackingNo);
        return OrderViewNormalizer.normalize(gateway.sellerOrder(safeOrderNo));
    }

    /** 只有「备货完成」可以发货；已发货/已完成/待支付等一律 400，并说明当前状态。 */
    private void requireShippable(OrderView order) {
        String status = order.status();
        if (OrderStatusCodes.SHIPPED.equals(status)) {
            throw BusinessException.badRequest("订单已发货，请勿重复填写运单");
        }
        if (!OrderStatusCodes.PACKED.equals(status)) {
            String statusText = order.statusText() == null ? status : order.statusText();
            throw BusinessException.badRequest("仅备货完成的订单可发货，当前状态：" + statusText);
        }
    }

    /** 运单号去空格；空值与格式由 DTO 注解拦，这里兜住「直接调 service」的场景。 */
    private static String normalizeTrackingNo(String trackingNo) {
        if (trackingNo == null || trackingNo.isBlank()) {
            throw BusinessException.badRequest("运单号必填");
        }
        return trackingNo.trim();
    }
}

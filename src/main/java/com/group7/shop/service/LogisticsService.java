package com.group7.shop.service;

import com.group7.shop.common.AccountGuard;
import com.group7.shop.common.BusinessException;
import com.group7.shop.dto.LogisticsView;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.LogisticsStatus;
import com.group7.shop.entity.Order;
import com.group7.shop.entity.Shipment;
import com.group7.shop.repository.OrderRepository;
import com.group7.shop.repository.ShipmentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 物流查询（挑战需求 C.2，华天遥负责；契约见《接口设计》11.5）。
 *
 * <p>职责边界（与李宇轩的发货域约定）：卖家发货只落「有这条物流记录」（物流商 + 运单号），
 * 轨迹由本域按发货时间 mock 生成。mock 规则——按发货时刻的偏移量确定性推进：
 * 待揽收=发货时刻、运输中=+30 分钟、派送中=+2 小时、已签收=+24 小时；
 * 时间未到的节点不出现在轨迹里，当前状态取最后一个已到达的节点。
 * 选短间隔是为了评审演示：发货后几分钟即可看到「运输中」。
 *
 * <p>轨迹是「物流记录 + 当前时间」的投影，不落库、不写推进任务——与购物车标注（迭代 4）同一设计哲学。
 */
@Service
public class LogisticsService {

    /** mock 时效：各节点距发货时刻的偏移。 */
    private static final Duration IN_TRANSIT_AFTER = Duration.ofMinutes(30);
    private static final Duration DELIVERING_AFTER = Duration.ofHours(2);
    private static final Duration SIGNED_AFTER = Duration.ofHours(24);

    private final OrderRepository orders;
    private final ShipmentRepository shipments;

    public LogisticsService(OrderRepository orders, ShipmentRepository shipments) {
        this.orders = orders;
        this.shipments = shipments;
    }

    /** 买家查询本人订单的物流轨迹；订单不存在 / 不是本人 / 尚未发货 → 404。 */
    @Transactional(readOnly = true)
    public LogisticsView query(Customer customer, String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            throw BusinessException.badRequest("订单号必填");
        }
        Order order = orders.findByOrderNo(orderNo.trim())
                .orElseThrow(() -> BusinessException.notFound("订单不存在"));
        AccountGuard.requirePrivateOwner("订单", order.getCustomerId(), customer);

        Shipment shipment = shipments.findByOrderId(order.getId())
                .orElseThrow(() -> BusinessException.notFound("订单尚未发货"));
        return buildView(order.getOrderNo(), shipment);
    }

    /** 按发货时间生成轨迹：只包含已到达的节点，当前状态取最后一个已到达节点。 */
    private LogisticsView buildView(String orderNo, Shipment shipment) {
        Instant shippedAt = shipment.getCreatedAt();
        Instant now = Instant.now();

        List<LogisticsView.Trace> traces = new ArrayList<>();
        LogisticsStatus current = LogisticsStatus.PICKUP;
        for (Stage stage : stages(shipment)) {
            if (now.isBefore(stage.time())) {
                break;      // stages 按时间升序，后面节点未到，轨迹到此为止
            }
            traces.add(new LogisticsView.Trace(stage.status().name(),
                    LogisticsCatalog.statusLabel(stage.status()), stage.time(), stage.description()));
            current = stage.status();
        }
        return new LogisticsView(orderNo, shipment.getCarrier().name(),
                LogisticsCatalog.carrierLabel(shipment.getCarrier()),
                shipment.getTrackingNo(), current.name(), List.copyOf(traces));
    }

    /** 四个节点及其 mock 时间与描述文案（时间升序）。 */
    private List<Stage> stages(Shipment shipment) {
        Instant shippedAt = shipment.getCreatedAt();
        String carrier = LogisticsCatalog.carrierLabel(shipment.getCarrier());
        return List.of(
                new Stage(LogisticsStatus.PICKUP, shippedAt, "包裹已由" + carrier + "揽收，等待发出"),
                new Stage(LogisticsStatus.IN_TRANSIT, shippedAt.plus(IN_TRANSIT_AFTER),
                        "包裹已到达转运中心，运输途中"),
                new Stage(LogisticsStatus.DELIVERING, shippedAt.plus(DELIVERING_AFTER),
                        "包裹正在派送中，请保持电话畅通"),
                new Stage(LogisticsStatus.SIGNED, shippedAt.plus(SIGNED_AFTER),
                        "包裹已签收，请前往订单页确认收货"));
    }

    /** 轨迹节点：状态 + mock 发生时间 + 描述。 */
    private record Stage(LogisticsStatus status, Instant time, String description) {
    }
}

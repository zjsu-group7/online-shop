package com.group7.shop.order;

import com.group7.shop.common.AccountGuard;
import com.group7.shop.common.BusinessException;
import com.group7.shop.entity.AfterSale;
import com.group7.shop.entity.AfterSaleStatus;
import com.group7.shop.entity.AfterSaleType;
import com.group7.shop.entity.Carrier;
import com.group7.shop.entity.CartItem;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.LogisticsStatus;
import com.group7.shop.entity.Order;
import com.group7.shop.entity.OrderItem;
import com.group7.shop.entity.OrderStatus;
import com.group7.shop.entity.PaymentChannel;
import com.group7.shop.entity.PaymentStatus;
import com.group7.shop.entity.Product;
import com.group7.shop.entity.ProductStatus;
import com.group7.shop.entity.Shipment;
import com.group7.shop.entity.ShippingAddress;
import com.group7.shop.repository.AfterSaleRepository;
import com.group7.shop.repository.CartItemRepository;
import com.group7.shop.repository.CustomerRepository;
import com.group7.shop.repository.OrderItemRepository;
import com.group7.shop.repository.OrderRepository;
import com.group7.shop.repository.PaymentRepository;
import com.group7.shop.repository.ProductRepository;
import com.group7.shop.repository.ShipmentRepository;
import com.group7.shop.repository.ShippingAddressRepository;
import com.group7.shop.service.OrderService;
import com.group7.shop.service.SellerService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 卖家发货 + 卖家售后处理 + 账号隔离扩展的集成测试（李宇轩负责，挑战需求 C.2 / C.3）。
 *
 * <p>覆盖五组契约要点（《接口设计》11.6 / 11.7 / 11.8）：
 * <ol>
 *   <li><b>发货</b>：仅「备货完成」可发货，成功后订单转「开始发货」、订单落运单号与物流商、
 *       同时生成一条「待揽收」物流记录；非法物流商 / 运单号 / 非 PACKED 状态 / 重复发货均 400；</li>
 *   <li><b>动作白名单</b>：卖家 {@code advance} 只接受 CONFIRM / PACK，SHIP / COMPLETE 被拒并提示正确入口；</li>
 *   <li><b>售后列表</b>：状态过滤 + 分页，非法状态 400；</li>
 *   <li><b>售后处理</b>：退款→支付记录置已退款（原路退回、幂等）、退货→回补库存、
 *       换货→退旧发新库存不变；重复标记 / 不存在 / 非法结果分别 400 / 404；</li>
 *   <li><b>账号隔离</b>：他人的收货地址、售后申请对当前客户一律 404，未登录 401。</li>
 * </ol>
 *
 * <p>卖家 token 由 {@code SellerService.login} 取得（系统唯一卖家账号）；
 * 买家侧身份走仓库直接落库，只有被测接口经 MockMvc 发起，保证测试聚焦在本域。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SellerShipmentAfterSaleIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private OrderService orders;
    @Autowired private SellerService sellerService;
    @Autowired private CustomerRepository customers;
    @Autowired private ProductRepository products;
    @Autowired private CartItemRepository cart;
    @Autowired private OrderRepository orderRepository;
    @Autowired private OrderItemRepository orderItems;
    @Autowired private PaymentRepository payments;
    @Autowired private ShipmentRepository shipments;
    @Autowired private AfterSaleRepository afterSales;
    @Autowired private ShippingAddressRepository addresses;

    /* ==================== 一、卖家发货 ==================== */

    @Test
    @DisplayName("发货：备货完成 + 运单号 + 物流商 → 开始发货，并生成待揽收物流记录")
    void shipMovesOrderToShippedAndCreatesPickupShipment() throws Exception {
        Order order = paidOrderPacked("发货商品", 5, 1);
        String token = sellerToken();

        mockMvc.perform(post("/api/seller/orders/{orderNo}/ship", order.getOrderNo())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"SF\",\"trackingNo\":\"SF1234567890\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("SHIPPED"))
                .andExpect(jsonPath("$.data.statusText").value("开始发货"))
                .andExpect(jsonPath("$.data.allowedActions").isEmpty());

        Order shipped = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals(OrderStatus.SHIPPED, shipped.getStatus());
        assertEquals(Carrier.SF, shipped.getCarrier());
        assertEquals("SF1234567890", shipped.getTrackingNo());

        Shipment shipment = shipments.findByOrderId(order.getId()).orElseThrow();
        assertEquals(Carrier.SF, shipment.getCarrier());
        assertEquals("SF1234567890", shipment.getTrackingNo());
        assertEquals(LogisticsStatus.PICKUP, shipment.getStatus());
        assertNotNull(shipment.getCreatedAt());
    }

    @Test
    @DisplayName("发货：非「备货完成」状态一律 400，且不改动订单与物流")
    void shipRejectsOrderNotPacked() throws Exception {
        Order order = paidOrder("未备货商品", 3, 1);
        Long orderId = order.getId();
        orders.advanceBySeller(orderId, OrderStatus.SELLER_CONFIRMED);
        String token = sellerToken();

        mockMvc.perform(post("/api/seller/orders/{orderNo}/ship", order.getOrderNo())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"YTO\",\"trackingNo\":\"YTO999888777\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("仅备货完成的订单可发货")));

        assertEquals(OrderStatus.SELLER_CONFIRMED, orderRepository.findById(orderId).orElseThrow().getStatus());
        assertTrue(shipments.findByOrderId(orderId).isEmpty());
    }

    @Test
    @DisplayName("发货：物流商不在白名单 / 运单号格式不合法 → 400")
    void shipRejectsInvalidCarrierAndTrackingNo() throws Exception {
        Order order = paidOrderPacked("参数校验商品", 2, 1);
        String token = sellerToken();

        mockMvc.perform(post("/api/seller/orders/{orderNo}/ship", order.getOrderNo())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"EMS\",\"trackingNo\":\"EMS123456789\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("物流商")));

        mockMvc.perform(post("/api/seller/orders/{orderNo}/ship", order.getOrderNo())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"SF\",\"trackingNo\":\"12\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/seller/orders/{orderNo}/ship", order.getOrderNo())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trackingNo\":\"SF1234567890\"}"))
                .andExpect(status().isBadRequest());

        assertEquals(OrderStatus.READY_TO_SHIP, orderRepository.findById(order.getId()).orElseThrow().getStatus());
        assertTrue(shipments.findByOrderId(order.getId()).isEmpty());
    }

    @Test
    @DisplayName("发货：未登录 401、订单不存在 404、重复发货 400")
    void shipRequiresSellerTokenAndSingleShipment() throws Exception {
        Order order = paidOrderPacked("重复发货商品", 2, 1);
        String body = "{\"carrier\":\"ZTO\",\"trackingNo\":\"ZTO123456789\"}";

        mockMvc.perform(post("/api/seller/orders/{orderNo}/ship", order.getOrderNo())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());

        String token = sellerToken();
        mockMvc.perform(post("/api/seller/orders/{orderNo}/ship", "NOT-EXIST-ORDER")
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/seller/orders/{orderNo}/ship", order.getOrderNo())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/seller/orders/{orderNo}/ship", order.getOrderNo())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("请勿重复")));
        assertEquals(1L, shipments.findAll().stream().filter(s -> s.getOrderId().equals(order.getId())).count());
    }

    @Test
    @DisplayName("卖家推进：SHIP / COMPLETE 已移出动作白名单，提示专用入口")
    void advanceRejectsShipAndCompleteActions() throws Exception {
        Order order = paidOrderPacked("动作白名单商品", 2, 1);
        String token = sellerToken();

        mockMvc.perform(post("/api/seller/orders/{orderNo}/advance", order.getOrderNo())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"SHIP\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("/ship")));

        mockMvc.perform(post("/api/seller/orders/{orderNo}/advance", order.getOrderNo())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"COMPLETE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("买家确认收货")));
    }

    /* ==================== 二、卖家售后处理 ==================== */

    @Test
    @DisplayName("售后列表：状态过滤 + 分页 + 非法状态 400")
    void sellerAfterSaleListFiltersByStatus() throws Exception {
        Order refundOrder = paidOrderPacked("售后列表商品A", 3, 1);
        Order returnOrder = paidOrderPacked("售后列表商品B", 3, 1);
        AfterSale pending = pendingAfterSale(refundOrder, AfterSaleType.REFUND);
        AfterSale resolved = pendingAfterSale(returnOrder, AfterSaleType.RETURN);
        resolved.resolve(AfterSaleType.RETURN);
        afterSales.save(resolved);
        String token = sellerToken();

        mockMvc.perform(get("/api/seller/after-sales")
                        .header("X-Token", token)
                        .param("status", "PENDING")
                        .param("page", "1")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(pending.getId()))
                .andExpect(jsonPath("$.data.items[0].type").value("REFUND"))
                .andExpect(jsonPath("$.data.items[0].status").value("PENDING"))
                .andExpect(jsonPath("$.data.items[0].orderNo").value(refundOrder.getOrderNo()))
                .andExpect(jsonPath("$.data.items[0].orderItemId").isNumber())
                .andExpect(jsonPath("$.data.items[0].images").isArray());

        mockMvc.perform(get("/api/seller/after-sales")
                        .header("X-Token", token)
                        .param("status", "resolved"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.items[0].result").value("RETURN"));

        mockMvc.perform(get("/api/seller/after-sales")
                        .header("X-Token", token)
                        .param("status", "DONE"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/seller/after-sales").param("status", "PENDING"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("售后处理-退款：支付记录置已退款（原路退回），订单状态不变，重复退款不重复标记")
    void resolveRefundMarksPaymentRefunded() throws Exception {
        Order order = paidOrderPacked("仅退款商品", 4, 2);
        AfterSale afterSale = pendingAfterSale(order, AfterSaleType.REFUND);
        String token = sellerToken();

        mockMvc.perform(post("/api/seller/after-sales/{id}/resolve", afterSale.getId())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"REFUND\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.result").value("REFUND"))
                .andExpect(jsonPath("$.data.orderNo").value(order.getOrderNo()));

        assertEquals(PaymentStatus.REFUNDED,
                payments.findByOrderId(order.getId()).orElseThrow().getStatus());
        // 售后不改变订单的 7 状态（SRS 3.9）。
        assertEquals(OrderStatus.READY_TO_SHIP, orderRepository.findById(order.getId()).orElseThrow().getStatus());
        assertEquals(AfterSaleStatus.RESOLVED, afterSales.findById(afterSale.getId()).orElseThrow().getStatus());

        // 重复标记同一条申请 → 400，不产生二次退款。
        mockMvc.perform(post("/api/seller/after-sales/{id}/resolve", afterSale.getId())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"REFUND\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("售后处理-退货：按件回补库存，缺货下架的商品恢复在售")
    void resolveReturnRestoresStock() throws Exception {
        Order order = paidOrderPacked("退货商品", 2, 1);
        Product product = products.findById(orderProductId(order)).orElseThrow();
        int stockBefore = product.getStock();
        AfterSale afterSale = pendingAfterSale(order, AfterSaleType.RETURN);
        String token = sellerToken();

        mockMvc.perform(post("/api/seller/after-sales/{id}/resolve", afterSale.getId())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"return\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("RETURN"));

        assertEquals(stockBefore + 1, products.findById(product.getId()).orElseThrow().getStock());
        assertEquals(ProductStatus.ON_SALE, products.findById(product.getId()).orElseThrow().getStatus());
    }

    @Test
    @DisplayName("售后处理-换货：退旧发新，库存总数不变")
    void resolveExchangeKeepsStockUnchanged() throws Exception {
        Order order = paidOrderPacked("换货商品", 3, 2);
        Product product = products.findById(orderProductId(order)).orElseThrow();
        int stockBefore = product.getStock();
        AfterSale afterSale = pendingAfterSale(order, AfterSaleType.EXCHANGE);
        String token = sellerToken();

        mockMvc.perform(post("/api/seller/after-sales/{id}/resolve", afterSale.getId())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"EXCHANGE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("EXCHANGE"));

        assertEquals(stockBefore, products.findById(product.getId()).orElseThrow().getStock());
    }

    @Test
    @DisplayName("售后处理：结果非法 400、申请不存在 404、已撤销售后不可标记 400")
    void resolveValidatesResultAndStatus() throws Exception {
        Order order = paidOrderPacked("校验商品", 2, 1);
        AfterSale cancelled = pendingAfterSale(order, AfterSaleType.REFUND);
        cancelled.cancel();
        afterSales.save(cancelled);
        String token = sellerToken();

        mockMvc.perform(post("/api/seller/after-sales/{id}/resolve", 999999L)
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"REFUND\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/seller/after-sales/{id}/resolve", cancelled.getId())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"REFUND\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("撤销")));

        AfterSale pending = pendingAfterSale(order, AfterSaleType.REFUND);
        mockMvc.perform(post("/api/seller/after-sales/{id}/resolve", pending.getId())
                        .header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"REPAIR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("处理结果")));
    }

    /* ==================== 三、账号隔离扩展 ==================== */

    @Test
    @DisplayName("AccountGuard：他人地址 / 售后按 404 隐藏，未登录 401")
    void accountGuardHidesOtherCustomersResources() {
        Customer owner = newCustomer();
        Customer stranger = newCustomer();
        ShippingAddress address = addresses.save(new ShippingAddress(owner.getId(), "收件人", "13800000000",
                "浙江", "杭州", "西湖", "文一西路 1 号", true));

        ShippingAddress found = AccountGuard.requireOwnedAddress(address, owner);
        assertEquals(address.getId(), found.getId());

        BusinessException addressDenied = assertThrows(BusinessException.class,
                () -> AccountGuard.requireOwnedAddress(address, stranger));
        assertEquals(HttpStatus.NOT_FOUND, addressDenied.getStatus());

        BusinessException addressMissing = assertThrows(BusinessException.class,
                () -> AccountGuard.requireOwnedAddress(null, owner));
        assertEquals(HttpStatus.NOT_FOUND, addressMissing.getStatus());

        Order order = paidOrderPacked("隔离商品", 2, 1);
        Customer orderOwner = customers.findById(order.getCustomerId()).orElseThrow();
        AfterSale afterSale = pendingAfterSale(order, AfterSaleType.REFUND);
        assertEquals(afterSale.getId(), AccountGuard.requireOwnedAfterSale(afterSale, orderOwner).getId());

        BusinessException afterSaleDenied = assertThrows(BusinessException.class,
                () -> AccountGuard.requireOwnedAfterSale(afterSale, stranger));
        assertEquals(HttpStatus.NOT_FOUND, afterSaleDenied.getStatus());

        BusinessException anonymous = assertThrows(BusinessException.class,
                () -> AccountGuard.requireOwnedAfterSale(afterSale, null));
        assertEquals(HttpStatus.UNAUTHORIZED, anonymous.getStatus());
    }

    /* ==================== 测试数据构造 ==================== */

    /** 造一个「已支付」的订单（库存已扣减、状态 PAID）。 */
    private Order paidOrder(String productName, int stock, int quantity) {
        Customer buyer = newCustomer();
        Product product = products.save(new Product(productName, "", new BigDecimal("20.00"), null, stock));
        CartItem item = cart.save(new CartItem(buyer.getId(), product.getId(), quantity));
        String orderNo = orders.checkout(buyer, List.of(item.getId())).order().orderNo();
        orders.pay(buyer.getId(), orderNo, PaymentChannel.ALIPAY);
        return orderRepository.findByOrderNo(orderNo).orElseThrow();
    }

    /** 造一个「已支付 + 商家确认 + 备货完成」，可直接发货的订单。 */
    private Order paidOrderPacked(String productName, int stock, int quantity) {
        Order order = paidOrder(productName, stock, quantity);
        orders.advanceBySeller(order.getId(), OrderStatus.SELLER_CONFIRMED);
        orders.advanceBySeller(order.getId(), OrderStatus.READY_TO_SHIP);
        return orderRepository.findById(order.getId()).orElseThrow();
    }

    /** 造一条待处理的售后申请（针对订单里的第一件商品）。 */
    private AfterSale pendingAfterSale(Order order, AfterSaleType type) {
        OrderItem item = orderItems.findByOrderIdOrderByIdAsc(order.getId()).get(0);
        AfterSale afterSale = new AfterSale(order.getId(), order.getCustomerId(), item.getId(),
                item.getProductId(), item.getProductName(), type, "商品与描述不符",
                "收到后发现外壳有明显划痕，希望处理", "/uploads/after-sale-1.png");
        return afterSales.save(afterSale);
    }

    private Long orderProductId(Order order) {
        return orderItems.findByOrderIdOrderByIdAsc(order.getId()).get(0).getProductId();
    }

    private Customer newCustomer() {
        Customer customer = new Customer("c_" + UUID.randomUUID().toString().substring(0, 8),
                "salt", "hash", "13800000000", null);
        customer.setToken(UUID.randomUUID().toString());
        customer.setTokenExpiresAt(Instant.now().plus(Duration.ofHours(1)));
        return customers.save(customer);
    }

    private String sellerToken() {
        return sellerService.login("seller", "12345678").token();
    }
}

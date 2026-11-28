package com.group7.shop.order;

import com.group7.shop.dto.CheckoutResult;
import com.group7.shop.entity.CartItem;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.OrderStatus;
import com.group7.shop.entity.Order;
import com.group7.shop.entity.OrderItem;
import com.group7.shop.entity.PaymentChannel;
import com.group7.shop.entity.PaymentStatus;
import com.group7.shop.entity.Product;
import com.group7.shop.entity.ShippingAddress;
import com.group7.shop.repository.CartItemRepository;
import com.group7.shop.repository.CustomerRepository;
import com.group7.shop.repository.ProductRepository;
import com.group7.shop.repository.PaymentRepository;
import com.group7.shop.repository.OrderRepository;
import com.group7.shop.repository.OrderItemRepository;
import com.group7.shop.repository.ShippingAddressRepository;
import com.group7.shop.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.time.Instant;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.group7.shop.common.BusinessException;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OrderCorePersistenceTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private OrderService orders;
    @Autowired private CustomerRepository customers;
    @Autowired private ProductRepository products;
    @Autowired private CartItemRepository cart;
    @Autowired private PaymentRepository payments;
    @Autowired private OrderRepository orderRepository;
    @Autowired private OrderItemRepository orderItems;
    @Autowired private ShippingAddressRepository addresses;
    @Autowired private OrderGatewayAdapter gateway;

    @Test
    void partialShortagePersistsOrderAndCompletingDeductsStock() {
        Customer buyer = customers.save(new Customer("order_" + UUID.randomUUID().toString().substring(0, 8),
                "salt", "hash", "13800000000", null));
        Product available = products.save(new Product("可买商品", "", new BigDecimal("19.50"), null, 3));
        Product shortage = products.save(new Product("缺货商品", "", new BigDecimal("10.00"), null, 1));
        CartItem accepted = cart.save(new CartItem(buyer.getId(), available.getId(), 2));
        CartItem rejected = cart.save(new CartItem(buyer.getId(), shortage.getId(), 2));

        CheckoutResult result = orders.checkout(buyer, List.of(accepted.getId(), rejected.getId()));
        assertNotNull(result.order());
        assertEquals(new BigDecimal("39.00"), result.order().totalAmount());
        assertEquals(1, result.order().items().size());
        assertEquals(1, result.rejected().size());
        assertEquals(rejected.getId(), result.rejected().get(0).cartItemId());
        assertEquals(2, products.findById(available.getId()).orElseThrow().getLockedStock());
        assertEquals(3, products.findById(available.getId()).orElseThrow().getStock());
        assertEquals(false, cart.existsById(accepted.getId()));
        assertEquals(true, cart.existsById(rejected.getId()));

        Long orderId = result.order().id();
        assertEquals(OrderStatus.PENDING_PAYMENT, result.order().status());
        orders.pay(buyer.getId(), result.order().orderNo(), PaymentChannel.ALIPAY);
        assertEquals(PaymentStatus.SUCCESS, payments.findByOrderId(orderId).orElseThrow().getStatus());
        assertThrows(BusinessException.class,
                () -> orders.pay(buyer.getId(), result.order().orderNo(), PaymentChannel.ALIPAY));
        assertEquals(1, products.findById(available.getId()).orElseThrow().getStock());
        assertEquals(0, products.findById(available.getId()).orElseThrow().getLockedStock());
        orders.advanceBySeller(orderId, OrderStatus.SELLER_CONFIRMED);
        orders.advanceBySeller(orderId, OrderStatus.READY_TO_SHIP);
        assertThrows(BusinessException.class,
                () -> gateway.advance(result.order().orderNo(), OrderAction.SHIP));
        assertEquals(OrderStatus.READY_TO_SHIP,
                orderRepository.findById(orderId).orElseThrow().getStatus());
        orders.advanceBySeller(orderId, OrderStatus.SHIPPED);
        orders.confirmReceipt(buyer.getId(), result.order().orderNo());
        assertEquals(1, products.findById(available.getId()).orElseThrow().getStock());
        assertEquals(0, products.findById(available.getId()).orElseThrow().getLockedStock());
        assertEquals(OrderStatus.COMPLETED, orders.listCustomerOrders(buyer.getId(), 1, 12)
                .getContent().get(0).status());
    }

    @Test
    void sellerCancellationRefundsPaidOrderWhileBuyerCannotCancel() {
        Customer buyer = customers.save(new Customer("refund_" + UUID.randomUUID().toString().substring(0, 8),
                "salt", "hash", "13800000000", null));
        Product product = products.save(new Product("退款商品", "", new BigDecimal("25.00"), null, 1));
        CartItem item = cart.save(new CartItem(buyer.getId(), product.getId(), 1));
        CheckoutResult result = orders.checkout(buyer, List.of(item.getId()));
        Long orderId = result.order().id();
        orders.pay(buyer.getId(), result.order().orderNo(), PaymentChannel.WECHAT);

        assertThrows(BusinessException.class, () -> orders.cancelByCustomer(buyer.getId(), orderId));
        orders.cancelBySeller(orderId);
        assertEquals(OrderStatus.CANCELLED, orders.listCustomerOrders(buyer.getId(), 1, 12)
                .getContent().get(0).status());
        assertEquals(1, products.findById(product.getId()).orElseThrow().getStock());
        assertEquals(com.group7.shop.entity.ProductStatus.ON_SALE,
                products.findById(product.getId()).orElseThrow().getStatus());
        assertEquals(PaymentChannel.WECHAT, payments.findByOrderId(orderId).orElseThrow().getChannel());
        assertEquals(PaymentStatus.REFUNDED, payments.findByOrderId(orderId).orElseThrow().getStatus());
        assertThrows(BusinessException.class, () -> orders.cancelByCustomer(buyer.getId(), orderId));
    }

    @Test
    void unpaidOrderOlderThanDayIsCancelledAndUnlocksStock() {
        Customer buyer = customers.save(new Customer("timeout_" + UUID.randomUUID().toString().substring(0, 8),
                "salt", "hash", "13800000000", null));
        Product product = products.save(new Product("超时商品", "", new BigDecimal("30.00"), null, 1));
        product.lockStock(1);
        Order order = new Order(UUID.randomUUID().toString(), buyer.getId(), new BigDecimal("30.00"), null);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        ReflectionTestUtils.setField(order, "createdAt", Instant.now().minus(Duration.ofHours(25)));
        order = orderRepository.saveAndFlush(order);
        orderItems.save(new OrderItem(order.getId(), product.getId(), product.getName(), product.getPrice(), 1));

        orders.cancelExpiredPayments();

        assertEquals(OrderStatus.CANCELLED, orderRepository.findById(order.getId()).orElseThrow().getStatus());
        assertEquals(0, products.findById(product.getId()).orElseThrow().getLockedStock());
        assertEquals(1, products.findById(product.getId()).orElseThrow().getStock());
    }

    @Test
    void buyerPaymentAndReceiptEndpointsRequireOwnerAndReturnContract() throws Exception {
        Customer buyer = new Customer("web_" + UUID.randomUUID().toString().substring(0, 8),
                "salt", "hash", "13800000000", null);
        buyer.setToken(UUID.randomUUID().toString());
        buyer.setTokenExpiresAt(Instant.now().plus(Duration.ofHours(1)));
        buyer = customers.save(buyer);
        Product product = products.save(new Product("接口商品", "", new BigDecimal("12.00"), null, 1));
        CartItem item = cart.save(new CartItem(buyer.getId(), product.getId(), 1));
        String orderNo = orders.checkout(buyer, List.of(item.getId())).order().orderNo();

        mockMvc.perform(get("/api/orders").header("X-Token", buyer.getToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].status").value("UNPAID"))
                .andExpect(jsonPath("$.data.items[0].allowedActions[0]").value("PAY"));

        mockMvc.perform(post("/api/orders/{orderNo}/pay", orderNo)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"BANK_CARD\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/orders/{orderNo}/pay", orderNo)
                        .header("X-Token", buyer.getToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"BANK_CARD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.order.status").value("PAID"))
                .andExpect(jsonPath("$.data.payment.channel").value("BANK_CARD"));
        Long orderId = orderRepository.findByOrderNo(orderNo).orElseThrow().getId();
        orders.advanceBySeller(orderId, OrderStatus.SELLER_CONFIRMED);
        orders.advanceBySeller(orderId, OrderStatus.READY_TO_SHIP);
        orders.advanceBySeller(orderId, OrderStatus.SHIPPED);
        mockMvc.perform(get("/api/orders").header("X-Token", buyer.getToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].allowedActions[0]").value("CONFIRM_RECEIPT"));
        mockMvc.perform(post("/api/orders/{orderNo}/confirm-receipt", orderNo)
                        .header("X-Token", buyer.getToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }

    @Test
    void checkoutUsesDefaultAddressAndRejectsAnotherBuyersAddress() {
        Customer buyer = customers.save(new Customer("addr_" + UUID.randomUUID().toString().substring(0, 8),
                "salt", "hash", "13800000000", null));
        Customer other = customers.save(new Customer("other_" + UUID.randomUUID().toString().substring(0, 8),
                "salt", "hash", "13800000000", null));
        ShippingAddress own = addresses.save(new ShippingAddress(buyer.getId(), "收件人", "13800000000",
                "浙江", "杭州", "西湖", "一号", true));
        ShippingAddress foreign = addresses.save(new ShippingAddress(other.getId(), "他人", "13800000000",
                "浙江", "杭州", "西湖", "二号", true));
        Product product = products.save(new Product("地址商品", "", new BigDecimal("10.00"), null, 2));
        CartItem item = cart.save(new CartItem(buyer.getId(), product.getId(), 1));

        assertThrows(BusinessException.class,
                () -> orders.checkout(buyer, List.of(item.getId()), foreign.getId()));
        CheckoutResult result = orders.checkout(buyer, List.of(item.getId()), null);
        assertEquals(own.getId(), orderRepository.findById(result.order().id()).orElseThrow().getAddressId());
    }
}

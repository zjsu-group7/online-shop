package com.group7.shop.service;

import com.group7.shop.dto.CustomerView;
import com.group7.shop.dto.RegisterRequest;
import com.group7.shop.entity.AfterSaleType;
import com.group7.shop.entity.CartItem;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.Order;
import com.group7.shop.entity.OrderItem;
import com.group7.shop.entity.OrderStatus;
import com.group7.shop.entity.PaymentChannel;
import com.group7.shop.entity.Product;
import com.group7.shop.repository.AfterSaleRepository;
import com.group7.shop.repository.CartItemRepository;
import com.group7.shop.repository.CustomerRepository;
import com.group7.shop.repository.OrderItemRepository;
import com.group7.shop.repository.OrderRepository;
import com.group7.shop.repository.ProductRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 买家侧售后申请集成测试（华天遥负责，挑战需求 C.3；契约《接口设计》11.6）。
 *
 * <p>覆盖要点：按单品发起（关联 orderItemId、他人订单商品 404）、图片约束
 * （≤5 张 / JPG-PNG / data URI 超 5MB）、撤销（PENDING 可撤、已撤重复撤 400、
 * 商家已处理撤 400）、列表账号隔离与未登录 401。卖家 resolve 的联动
 * （退款/回补库存）已在 SellerShipmentAfterSaleIntegrationTest 覆盖，本类不重复。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BuyerAfterSaleTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private CustomerService customerService;
    @Autowired private SellerService sellerService;
    @Autowired private OrderService orderService;
    @Autowired private SellerShipmentService shipmentService;
    @Autowired private CustomerRepository customers;
    @Autowired private ProductRepository products;
    @Autowired private CartItemRepository cart;
    @Autowired private OrderRepository orderRepository;
    @Autowired private OrderItemRepository orderItems;
    @Autowired private AfterSaleRepository afterSales;

    /* ==================== 测试数据构造 ==================== */

    private Customer buyerCustomer(String tag) {
        String username = "c5as_" + tag + "_" + UUID.randomUUID().toString().substring(0, 8);
        CustomerView view = customerService.register(
                new RegisterRequest(username, "password123", "13800000000", null));
        return customers.findById(view.id()).orElseThrow();
    }

    private String buyerToken(String tag) {
        CustomerView view = customerService.register(
                new RegisterRequest("c5as_" + tag + "_" + UUID.randomUUID().toString().substring(0, 8),
                        "password123", "13800000000", null));
        return customerService.login(view.username(), "password123").token();
    }

    private String tokenOf(Customer customer) {
        return customerService.login(customer.getUsername(), "password123").token();
    }

    private String sellerToken() {
        return sellerService.login("seller", "12345678").token();
    }

    /** 造一个「已发货」订单（可发起售后的最常见场景）。 */
    private Order shippedOrder(Customer buyer, String productName, int stock, int quantity) {
        Product product = products.save(new Product(productName, "", new BigDecimal("20.00"), null, stock));
        CartItem item = cart.save(new CartItem(buyer.getId(), product.getId(), quantity));
        String orderNo = orderService.checkout(buyer, List.of(item.getId())).order().orderNo();
        orderService.pay(buyer.getId(), orderNo, PaymentChannel.ALIPAY);
        Order order = orderRepository.findByOrderNo(orderNo).orElseThrow();
        orderService.advanceBySeller(order.getId(), OrderStatus.SELLER_CONFIRMED);
        orderService.advanceBySeller(order.getId(), OrderStatus.READY_TO_SHIP);
        shipmentService.ship(orderNo, new com.group7.shop.dto.ShipRequest("SF", "SF1234567890"));
        return orderRepository.findByOrderNo(orderNo).orElseThrow();
    }

    private OrderItem firstItem(Order order) {
        return orderItems.findByOrderIdOrderByIdAsc(order.getId()).get(0);
    }

    private String createBody(Long orderItemId, String type, List<String> images) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("orderItemId", orderItemId);
        body.put("type", type);
        body.put("title", "商品与描述不符");
        body.put("description", "收到后发现外壳有明显划痕，希望处理");
        if (images != null) {
            body.put("images", images);
        }
        return objectMapper.writeValueAsString(body);
    }

    private long createAfterSale(String token, Order order, String type) throws Exception {
        String response = mockMvc.perform(post("/api/customer/after-sales").header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(firstItem(order).getId(), type, null)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("id").asLong();
    }
    /* ==================== 一、发起与查看 ==================== */

    @Test
    @DisplayName("TC-AS01 发起售后成功：PENDING、关联订单号与商品、详情与列表一致")
    void createAndViewAfterSale() throws Exception {
        Customer buyer = buyerCustomer("as1");
        Order order = shippedOrder(buyer, "售后商品", 5, 1);
        String token = tokenOf(buyer);

        mockMvc.perform(post("/api/customer/after-sales").header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(firstItem(order).getId(), "REFUND", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.result").doesNotExist())
                .andExpect(jsonPath("$.data.type").value("REFUND"))
                .andExpect(jsonPath("$.data.orderNo").value(order.getOrderNo()))
                .andExpect(jsonPath("$.data.productName").value("售后商品"))
                .andExpect(jsonPath("$.data.images.length()").value(0));

        mockMvc.perform(get("/api/customer/after-sales").header("X-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].status").value("PENDING"));

        long id = afterSales.findByCustomerIdOrderByIdDesc(buyer.getId()).get(0).getId();
        mockMvc.perform(get("/api/customer/after-sales/{id}", id).header("X-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id));
    }

    @Test
    @DisplayName("TC-AS01b 订单列表回传 orderItemId，买家可直接据其发起售后（前后端契约）")
    void orderListExposesOrderItemId() throws Exception {
        Customer buyer = buyerCustomer("as1b");
        Order order = shippedOrder(buyer, "契约商品", 3, 2);
        String token = tokenOf(buyer);
        long expectedItemId = firstItem(order).getId();

        // 前端 after-sale.js 从订单明细里取 orderItemId 作为售后入口，视图缺该字段会导致无法发起
        mockMvc.perform(get("/api/orders").header("X-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].orderNo").value(order.getOrderNo()))
                .andExpect(jsonPath("$.data.items[0].items[0].orderItemId").value(expectedItemId));

        mockMvc.perform(post("/api/customer/after-sales").header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(expectedItemId, "RETURN", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    @DisplayName("TC-AS02 发起售后用他人的 orderItemId → 404（防越权枚举）")
    void createWithForeignOrderItem() throws Exception {
        Customer owner = buyerCustomer("as2o");
        Order order = shippedOrder(owner, "隔离售后商品", 5, 1);
        Long foreignItemId = firstItem(order).getId();
        String strangerToken = buyerToken("as2s");

        mockMvc.perform(post("/api/customer/after-sales").header("X-Token", strangerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(foreignItemId, "REFUND", null)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("TC-AS03 图片约束：超 5 张 400、非 JPG/PNG 400、data URI 超 5MB 400")
    void imageValidation() throws Exception {
        Customer buyer = buyerCustomer("as3");
        Order order = shippedOrder(buyer, "图片校验商品", 5, 1);
        String token = tokenOf(buyer);
        Long itemId = firstItem(order).getId();

        List<String> six = List.of("/a.png", "/b.png", "/c.png", "/d.png", "/e.png", "/f.png");
        mockMvc.perform(post("/api/customer/after-sales").header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(itemId, "REFUND", six)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/customer/after-sales").header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(itemId, "REFUND", List.of("/photo.gif"))))
                .andExpect(status().isBadRequest());

        String bigBase64 = "A".repeat(7 * 1024 * 1024);
        mockMvc.perform(post("/api/customer/after-sales").header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(itemId, "REFUND", List.of("data:image/png;base64," + bigBase64))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("TC-AS04 合法 PNG data URI 图片通过，出参拆成数组")
    void validImageAccepted() throws Exception {
        Customer buyer = buyerCustomer("as4");
        Order order = shippedOrder(buyer, "合法图片商品", 5, 1);

        mockMvc.perform(post("/api/customer/after-sales").header("X-Token", tokenOf(buyer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(firstItem(order).getId(), "RETURN",
                                List.of("/uploads/evidence-1.png", "/uploads/evidence-2.jpg"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.images.length()").value(2));
    }

    /* ==================== 二、撤销与隔离 ==================== */

    @Test
    @DisplayName("TC-AS05 撤销成功转 CANCELLED；重复撤销 400")
    void cancelThenRejectRepeat() throws Exception {
        Customer buyer = buyerCustomer("as5");
        Order order = shippedOrder(buyer, "撤销商品", 5, 1);
        String token = tokenOf(buyer);
        long id = createAfterSale(token, order, "REFUND");

        mockMvc.perform(post("/api/customer/after-sales/{id}/cancel", id).header("X-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        mockMvc.perform(post("/api/customer/after-sales/{id}/cancel", id).header("X-Token", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("已撤销")));
    }

    @Test
    @DisplayName("TC-AS06 商家已处理（RESOLVED）后买家撤销 → 400")
    void cancelAfterResolved() throws Exception {
        Customer buyer = buyerCustomer("as6");
        Order order = shippedOrder(buyer, "已处理撤销商品", 5, 1);
        String token = tokenOf(buyer);
        long id = createAfterSale(token, order, "RETURN");

        mockMvc.perform(post("/api/seller/after-sales/{id}/resolve", id)
                        .header("X-Token", sellerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"RETURN\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/customer/after-sales/{id}/cancel", id).header("X-Token", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("已处理")));
    }

    @Test
    @DisplayName("TC-AS07 未登录 401；列表账号隔离（B 看不到 A 的申请）")
    void authAndIsolation() throws Exception {
        Customer buyer = buyerCustomer("as7");
        Order order = shippedOrder(buyer, "隔离售后商品", 5, 1);
        createAfterSale(tokenOf(buyer), order, "REFUND");

        mockMvc.perform(post("/api/customer/after-sales")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(firstItem(order).getId(), "REFUND", null)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/customer/after-sales").header("X-Token", buyerToken("as7s")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }
}

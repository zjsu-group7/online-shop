package com.group7.shop.service;

import com.group7.shop.dto.CustomerView;
import com.group7.shop.dto.RegisterRequest;
import com.group7.shop.dto.ShipRequest;
import com.group7.shop.entity.CartItem;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.Order;
import com.group7.shop.entity.OrderStatus;
import com.group7.shop.entity.PaymentChannel;
import com.group7.shop.entity.Product;
import com.group7.shop.repository.CartItemRepository;
import com.group7.shop.repository.CustomerRepository;
import com.group7.shop.repository.OrderRepository;
import com.group7.shop.repository.ProductRepository;
import com.group7.shop.repository.ShipmentRepository;
import com.group7.shop.repository.ShippingAddressRepository;
import com.group7.shop.service.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 买家侧收货地址 + 物流查询集成测试（华天遥负责，挑战需求 C.2；契约《接口设计》11.4 / 11.5）。
 *
 * <p>覆盖要点：地址 CRUD 与默认唯一（首地址自动默认、设新默认旧失效、他人地址 404、未登录 401）；
 * 物流 mock 轨迹按发货时间推进（未发货 404、待揽收、推进到运输中/已签收、他人订单 404）。
 * 与李宇轩的 SellerShipmentAfterSaleIntegrationTest（卖家侧）互补，本类只打买家端点。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BuyerAddressLogisticsTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private CustomerService customerService;
    @Autowired private SellerShipmentService shipmentService;
    @Autowired private OrderService orderService;
    @Autowired private CustomerRepository customers;
    @Autowired private ProductRepository products;
    @Autowired private CartItemRepository cart;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ShipmentRepository shipments;
    @Autowired private ShippingAddressRepository addresses;

    /* ==================== 测试数据构造 ==================== */

    private String addressBody(String name, String phone, Boolean isDefault) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("recipientName", name);
        body.put("phone", phone);
        body.put("province", "浙江省");
        body.put("city", "杭州市");
        body.put("district", "西湖区");
        body.put("detail", "文一西路 100 号");
        if (isDefault != null) {
            body.put("isDefault", isDefault);
        }
        return objectMapper.writeValueAsString(body);
    }

    private long createAddress(String token, String name, String phone, Boolean isDefault) throws Exception {
        String response = mockMvc.perform(post("/api/customer/addresses").header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content(addressBody(name, phone, isDefault)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("id").asLong();
    }

    private Customer buyerCustomer(String tag) {
        String username = "c5_" + tag + "_" + UUID.randomUUID().toString().substring(0, 8);
        CustomerView view = customerService.register(
                new RegisterRequest(username, "password123", "13800000000", null));
        return customers.findById(view.id()).orElseThrow();
    }

    private String buyerToken(String tag) {
        CustomerView view = customerService.register(
                new RegisterRequest("c5_" + tag + "_" + UUID.randomUUID().toString().substring(0, 8),
                        "password123", "13800000000", null));
        return customerService.login(view.username(), "password123").token();
    }

    private String tokenOf(Customer customer) {
        return customerService.login(customer.getUsername(), "password123").token();
    }

    /** 造一个「已支付」订单（checkout → pay）。 */
    private Order paidOrder(Customer buyer, String productName, int stock, int quantity) {
        Product product = products.save(new Product(productName, "", new BigDecimal("20.00"), null, stock));
        CartItem item = cart.save(new CartItem(buyer.getId(), product.getId(), quantity));
        String orderNo = orderService.checkout(buyer, List.of(item.getId())).order().orderNo();
        orderService.pay(buyer.getId(), orderNo, PaymentChannel.ALIPAY);
        return orderRepository.findByOrderNo(orderNo).orElseThrow();
    }

    /** 造一个「已发货」订单（支付 → 卖家确认 → 备货 → 发货）。 */
    private Order shippedOrder(Customer buyer, String productName, int stock, int quantity) {
        Order order = paidOrder(buyer, productName, stock, quantity);
        orderService.advanceBySeller(order.getId(), OrderStatus.SELLER_CONFIRMED);
        orderService.advanceBySeller(order.getId(), OrderStatus.READY_TO_SHIP);
        shipmentService.ship(order.getOrderNo(), new ShipRequest("SF", "SF1234567890"));
        return orderRepository.findByOrderNo(order.getOrderNo()).orElseThrow();
    }

    /** 平移物流记录的发货时间，模拟 mock 时效推进。 */
    private void shiftShipmentTime(Order order, Duration offset) {
        com.group7.shop.entity.Shipment shipment =
                shipments.findByOrderId(order.getId()).orElseThrow();
        ReflectionTestUtils.setField(shipment, "createdAt", Instant.now().plus(offset));
        shipments.save(shipment);
    }
    /* ==================== 一、收货地址 ==================== */

    @Test
    @DisplayName("TC-AD01 新增首地址自动成为默认")
    void firstAddressBecomesDefault() throws Exception {
        String token = buyerToken("ad1");

        mockMvc.perform(post("/api/customer/addresses").header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("张三", "13800000001", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.isDefault").value(true));

        mockMvc.perform(get("/api/customer/addresses").header("X-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].isDefault").value(true));
    }

    @Test
    @DisplayName("TC-AD02 设为默认后旧默认自动失效（唯一性），列表默认在前")
    void setDefaultSwitchesUniquely() throws Exception {
        String token = buyerToken("ad2");
        long id1 = createAddress(token, "李四", "13800000002", null);
        long id2 = createAddress(token, "王五", "13800000003", null);

        mockMvc.perform(put("/api/customer/addresses/{id}/default", id2).header("X-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id2))
                .andExpect(jsonPath("$.data.isDefault").value(true));

        mockMvc.perform(get("/api/customer/addresses").header("X-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(id2))
                .andExpect(jsonPath("$.data.items[0].isDefault").value(true))
                .andExpect(jsonPath("$.data.items[1].id").value(id1))
                .andExpect(jsonPath("$.data.items[1].isDefault").value(false));
    }

    @Test
    @DisplayName("TC-AD03 修改地址：isDefault 缺省保持原值，显式 true 切换默认")
    void updateKeepsDefaultWhenOmitted() throws Exception {
        String token = buyerToken("ad3");
        long id1 = createAddress(token, "赵六", "13800000004", null);
        long id2 = createAddress(token, "钱七", "13800000005", true);

        mockMvc.perform(put("/api/customer/addresses/{id}", id1).header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("赵六二", "13800000004", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recipientName").value("赵六二"))
                .andExpect(jsonPath("$.data.isDefault").value(false));

        mockMvc.perform(get("/api/customer/addresses").header("X-Token", token))
                .andExpect(jsonPath("$.data.items[0].id").value(id2))
                .andExpect(jsonPath("$.data.items[0].isDefault").value(true));

        mockMvc.perform(put("/api/customer/addresses/{id}", id1).header("X-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("赵六二", "13800000004", true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.isDefault").value(true));

        mockMvc.perform(get("/api/customer/addresses").header("X-Token", token))
                .andExpect(jsonPath("$.data.items[0].id").value(id1))
                .andExpect(jsonPath("$.data.items[1].isDefault").value(false));
    }

    @Test
    @DisplayName("TC-AD04 删除本人地址成功；删除/设默认他人地址一律 404")
    void deleteOwnOnly() throws Exception {
        String tokenA = buyerToken("ad4a");
        String tokenB = buyerToken("ad4b");
        long idA = createAddress(tokenA, "孙八", "13800000006", null);

        mockMvc.perform(delete("/api/customer/addresses/{id}", idA).header("X-Token", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/customer/addresses/{id}/default", idA).header("X-Token", tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/customer/addresses/{id}", idA).header("X-Token", tokenA))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/customer/addresses").header("X-Token", tokenA))
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    @DisplayName("TC-AD05 地址接口未登录 401；必填字段缺失 400")
    void addressAuthAndValidation() throws Exception {
        mockMvc.perform(get("/api/customer/addresses")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/customer/addresses").header("X-Token", buyerToken("ad5"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientName\":\"\",\"phone\":\"\",\"province\":\"\",\"city\":\"\",\"district\":\"\",\"detail\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    /* ==================== 二、物流查询 ==================== */

    @Test
    @DisplayName("TC-LG01 未发货订单查物流 404「订单尚未发货」")
    void logisticsBeforeShipment() throws Exception {
        Customer buyer = buyerCustomer("lg1");
        Order order = paidOrder(buyer, "物流未发货商品", 5, 1);

        mockMvc.perform(get("/api/orders/{orderNo}/logistics", order.getOrderNo())
                        .header("X-Token", tokenOf(buyer)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("订单尚未发货"));
    }

    @Test
    @DisplayName("TC-LG02 发货后查询：待揽收 + 承运商信息 + 单条轨迹")
    void logisticsRightAfterShip() throws Exception {
        Customer buyer = buyerCustomer("lg2");
        Order order = shippedOrder(buyer, "物流发货商品", 5, 1);

        mockMvc.perform(get("/api/orders/{orderNo}/logistics", order.getOrderNo())
                        .header("X-Token", tokenOf(buyer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderNo").value(order.getOrderNo()))
                .andExpect(jsonPath("$.data.carrier").value("SF"))
                .andExpect(jsonPath("$.data.carrierText").value("顺丰"))
                .andExpect(jsonPath("$.data.trackingNo").value("SF1234567890"))
                .andExpect(jsonPath("$.data.status").value("PICKUP"))
                .andExpect(jsonPath("$.data.traces.length()").value(1))
                .andExpect(jsonPath("$.data.traces[0].statusText").value("待揽收"));
    }

    @Test
    @DisplayName("TC-LG03 mock 时间推进：+40 分钟运输中（2 条轨迹），+25 小时已签收（4 条轨迹）")
    void logisticsProgressesWithMockTime() throws Exception {
        Customer buyer = buyerCustomer("lg3");
        Order order = shippedOrder(buyer, "物流推进商品", 5, 1);

        shiftShipmentTime(order, Duration.ofMinutes(-40));
        mockMvc.perform(get("/api/orders/{orderNo}/logistics", order.getOrderNo())
                        .header("X-Token", tokenOf(buyer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.data.traces.length()").value(2));

        shiftShipmentTime(order, Duration.ofHours(-25));
        mockMvc.perform(get("/api/orders/{orderNo}/logistics", order.getOrderNo())
                        .header("X-Token", tokenOf(buyer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SIGNED"))
                .andExpect(jsonPath("$.data.traces.length()").value(4))
                .andExpect(jsonPath("$.data.traces[3].statusText").value("已签收"));
    }

    @Test
    @DisplayName("TC-LG04 他人订单查物流 404；未登录 401")
    void logisticsOwnershipAndAuth() throws Exception {
        Customer buyer = buyerCustomer("lg4");
        Order order = shippedOrder(buyer, "物流隔离商品", 5, 1);
        String strangerToken = buyerToken("lg4s");

        mockMvc.perform(get("/api/orders/{orderNo}/logistics", order.getOrderNo())
                        .header("X-Token", strangerToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/orders/{orderNo}/logistics", order.getOrderNo()))
                .andExpect(status().isUnauthorized());
    }
}

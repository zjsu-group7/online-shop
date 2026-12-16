package com.group7.shop.agent;

import com.group7.shop.entity.AgentCart;
import com.group7.shop.entity.Category;
import com.group7.shop.entity.Product;
import com.group7.shop.repository.AgentCartRepository;
import com.group7.shop.repository.CategoryRepository;
import com.group7.shop.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 阶段 2 Cart 四端点集成测试（迭代 6，负责人：华天遥）。
 */
@SpringBootTest(properties = {
        "agent.api-key=test-agent-key",
        "agent.public-base-url=https://shop.example.com/"
})
@AutoConfigureMockMvc
class AgentCartIntegrationTest {

    private static final String BEARER = "Bearer test-agent-key";
    private static final String API_VERSION = "2026-11-19";
    private static final String CART = "/carts";
    private static final Pattern ID_PATTERN = Pattern.compile("\"id\":\"([^\"]+)\"");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AgentCartRepository cartRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private CategoryRepository categoryRepository;

    private Long productId;
    private Long secondProductId;

    @BeforeEach
    void prepareData() {
        cartRepository.deleteAll();
        productRepository.deleteAll();
        categoryRepository.deleteAll();

        Category root = categoryRepository.save(new Category("水具", null, 0));
        Category leaf = categoryRepository.save(new Category("保温杯", root.getId(), 0));
        Product cup = productRepository.save(new Product(
                "不锈钢保温杯 500ml", "316 不锈钢", new BigDecimal("89.00"), null, leaf.getId(), 120));
        Product bottle = productRepository.save(new Product(
                "运动水壶", "Tritan 材质", new BigDecimal("25.50"), null, leaf.getId(), 80));
        productId = cup.getId();
        secondProductId = bottle.getId();
    }

    @Test
    @DisplayName("POST /carts：创建返回 201，金额为分、id 为 P-{id}、24h 过期")
    void createCart() throws Exception {
        MvcResult result = mockMvc.perform(post(CART)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .header("Idempotency-Key", key("create"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"line_items":[{"id":"P-%d","quantity":2}],"buyer":{"email":"agent@example.com"}}
                                """.formatted(productId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.line_items[0].id").value("P-" + productId))
                .andExpect(jsonPath("$.line_items[0].item.id").value("P-" + productId))
                .andExpect(jsonPath("$.line_items[0].item.name").value("不锈钢保温杯 500ml"))
                .andExpect(jsonPath("$.line_items[0].item.unit_amount").value(8900))
                .andExpect(jsonPath("$.line_items[0].quantity").value(2))
                .andExpect(jsonPath("$.line_items[0].totals[0].amount").value(17800))
                .andExpect(jsonPath("$.buyer.email").value("agent@example.com"))
                .andExpect(jsonPath("$.currency").value("CNY"))
                .andExpect(jsonPath("$.totals[0].type").value("subtotal"))
                .andExpect(jsonPath("$.totals[0].amount").value(17800))
                .andExpect(jsonPath("$.continue_url").isNotEmpty())
                .andExpect(jsonPath("$.expires_at").isNotEmpty())
                .andReturn();

        String id = cartId(result);
        assertEquals("https://shop.example.com/carts/" + id, responseValue(result, "continue_url"));
        AgentCart saved = cartRepository.findById(id).orElseThrow();
        long ttlSeconds = Duration.between(saved.getCreatedAt(), saved.getExpiresAt()).getSeconds();
        assertEquals(24L * 60 * 60 - 1, ttlSeconds);
    }

    @Test
    @DisplayName("重复商品 id 合并数量，避免 Cart 出现同商品多行")
    void duplicateLinesAreMerged() throws Exception {
        mockMvc.perform(post(CART)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .header("Idempotency-Key", key("duplicate"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"line_items":[{"id":"P-%d","quantity":1},{"id":"P-%d","quantity":2}]}
                                """.formatted(productId, productId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.line_items.length()").value(1))
                .andExpect(jsonPath("$.line_items[0].quantity").value(3))
                .andExpect(jsonPath("$.totals[0].amount").value(26700));
    }

    @Test
    @DisplayName("GET /carts/{id}：可检索已创建 Cart")
    void getCart() throws Exception {
        String id = createCartAndReturnId(key("get"));
        mockMvc.perform(get(CART + "/" + id)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.line_items[0].item.unit_amount").value(8900));
    }

    @Test
    @DisplayName("PUT /carts/{id}：全量替换 line_items 并重新估算金额")
    void replaceCart() throws Exception {
        String id = createCartAndReturnId(key("replace-create"));
        mockMvc.perform(put(CART + "/" + id)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"line_items":[{"id":"P-%d","quantity":2}]}
                                """.formatted(secondProductId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.line_items.length()").value(1))
                .andExpect(jsonPath("$.line_items[0].id").value("P-" + secondProductId))
                .andExpect(jsonPath("$.line_items[0].item.unit_amount").value(2550))
                .andExpect(jsonPath("$.totals[0].amount").value(5100));
    }

    @Test
    @DisplayName("POST /carts/{id}/cancel：取消后返回快照，再次检索 404 CART_NOT_FOUND")
    void cancelCart() throws Exception {
        String id = createCartAndReturnId(key("cancel-create"));
        mockMvc.perform(post(CART + "/" + id + "/cancel")
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .header("Idempotency-Key", key("cancel")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));

        mockMvc.perform(get(CART + "/" + id)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("invalid_request"))
                .andExpect(jsonPath("$.code").value("CART_NOT_FOUND"));
    }

    @Test
    @DisplayName("过期 Cart 检索返回 404 CART_NOT_FOUND")
    void expiredCartIsNotFound() throws Exception {
        String id = createCartAndReturnId(key("expired-create"));
        AgentCart cart = cartRepository.findById(id).orElseThrow();
        cart.setExpiresAt(Instant.now().minusSeconds(1));
        cartRepository.save(cart);

        mockMvc.perform(get(CART + "/" + id)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CART_NOT_FOUND"));
    }

    @Test
    @DisplayName("不存在 Cart / 非法商品 id / 非法数量返回协议错误对象")
    void invalidInputsReturnProtocolErrors() throws Exception {
        mockMvc.perform(get(CART + "/cart-not-exists")
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CART_NOT_FOUND"));

        mockMvc.perform(post(CART)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .header("Idempotency-Key", key("bad-id"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"line_items\":[{\"id\":\"1002\",\"quantity\":1}]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"))
                .andExpect(jsonPath("$.param").value("$.line_items[0].id"));

        mockMvc.perform(post(CART)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .header("Idempotency-Key", key("bad-qty"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"line_items\":[{\"id\":\"P-%d\",\"quantity\":0}]}".formatted(productId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.line_items[0].quantity"));
    }

    @Test
    @DisplayName("Bearer 鉴权、API-Version、Idempotency-Key 缺失均返回对应协议错误")
    void requiredHeadersAreEnforced() throws Exception {
        mockMvc.perform(get(CART + "/cart-any").header("API-Version", API_VERSION))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.param").value("$.headers.Authorization"));

        mockMvc.perform(get(CART + "/cart-any").header("Authorization", BEARER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.headers.API-Version"));

        mockMvc.perform(post(CART)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"line_items\":[{\"id\":\"P-%d\",\"quantity\":1}]}".formatted(productId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.headers.Idempotency-Key"));
    }

    @Test
    @DisplayName("相同 Idempotency-Key 重放 POST /carts：不重复建 Cart")
    void idempotencyReplay() throws Exception {
        String key = key("replay");
        String body = """
                {"line_items":[{"id":"P-%d","quantity":1}]}
                """.formatted(productId);

        MvcResult first = mockMvc.perform(post(CART)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        MvcResult second = mockMvc.perform(post(CART)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn();

        assertEquals(cartId(first), cartId(second));
        assertEquals(1, cartRepository.count());
    }

    @Test
    @DisplayName("Cart 只估算价格，不扣库存、不改商品状态")
    void cartDoesNotChangeStock() throws Exception {
        Product before = productRepository.findById(productId).orElseThrow();
        int stock = before.getStock();
        int locked = before.getLockedStock();

        createCartAndReturnId(key("stock"));

        Product after = productRepository.findById(productId).orElseThrow();
        assertEquals(stock, after.getStock());
        assertEquals(locked, after.getLockedStock());
    }

    private String createCartAndReturnId(String idempotencyKey) throws Exception {
        MvcResult result = mockMvc.perform(post(CART)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"line_items\":[{\"id\":\"P-%d\",\"quantity\":2}]}".formatted(productId)))
                .andExpect(status().isCreated())
                .andReturn();
        return cartId(result);
    }

    private String cartId(MvcResult result) throws Exception {
        return responseValue(result, "id");
    }

    private String responseValue(MvcResult result, String field) throws Exception {
        Pattern pattern = Pattern.compile("\"" + field + "\":\"([^\"]+)\"");
        Matcher matcher = pattern.matcher(result.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new AssertionError("响应中缺少字段：" + field);
        }
        return matcher.group(1);
    }

    private String key(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }
}

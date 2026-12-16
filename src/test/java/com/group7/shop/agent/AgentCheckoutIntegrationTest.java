package com.group7.shop.agent;

import com.group7.shop.entity.OrderStatus;
import com.group7.shop.entity.Product;
import com.group7.shop.repository.CustomerRepository;
import com.group7.shop.repository.OrderItemRepository;
import com.group7.shop.repository.OrderRepository;
import com.group7.shop.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"agent.api-key=checkout-test", "agent.public-base-url=https://shop.example/",
        "spring.datasource.url=jdbc:h2:mem:checkout-agent;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
class AgentCheckoutIntegrationTest {
    private static final String ROOT = "/checkout_sessions";
    private static final String VERSION = "2026-11-19";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ProductRepository products;
    @Autowired OrderRepository orders;
    @Autowired OrderItemRepository items;
    @Autowired CustomerRepository customers;
    private Product product;

    @BeforeEach
    void setup() {
        product = products.save(new Product("水杯", "测试", new BigDecimal("19.98"), null, 3));
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder req) {
        return req.header("Authorization", "Bearer checkout-test").header("API-Version", VERSION);
    }

    private ResultActions send(String url, String body, String key) throws Exception {
        return mvc.perform(auth(post(url)).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions send(String url, String body) throws Exception {
        return send(url, body, UUID.randomUUID().toString());
    }

    private JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    private String lines(int quantity) {
        return """
                {"line_items":[{"id":"P-%d","quantity":%d,"unit_price":1}]}
                """.formatted(product.getId(), quantity);
    }

    private String create(String body) throws Exception {
        return ROOT + "/" + read(send(ROOT, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("in_progress"))).get("id").asString();
    }

    @Test
    void feedCartCheckoutAndOrder() throws Exception {
        String id = "P-" + product.getId();
        var feed = read(mvc.perform(auth(get("/api/agent/feed"))).andExpect(status().isOk()));
        assertTrue(feed.get("products").values().stream().anyMatch(p -> id.equals(p.get("id").asString())));
        var cart = read(send("/carts", lines(2)).andExpect(status().isCreated()));
        String url = create("""
                {"cart_id":"%s","buyer":{"id":"external-1"},"currency":"CNY"}
                """.formatted(cart.get("id").asString()));
        mvc.perform(auth(get(url))).andExpect(status().isOk())
                .andExpect(jsonPath("$.line_items[0].unit_price").value(1998))
                .andExpect(jsonPath("$.totals[0].amount").value(3996))
                .andExpect(jsonPath("$.messages").isArray()).andExpect(jsonPath("$.links[0].rel").value("self"));
        product.setPrice(new BigDecimal("20.01"));
        products.save(product);
        var result = read(send(url + "/complete", """
                {"buyer":{"email":"test@example.org"}}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.line_items[0].line_total").value(4002)));
        String no = result.get("order").get("id").asString();
        mvc.perform(auth(get(url))).andExpect(jsonPath("$.order.permalink_url").value("https://shop.example/orders/" + no))
                .andExpect(jsonPath("$.order.checkout_session_id").value(result.get("id").asString()));
        var order = orders.findByOrderNo(no).orElseThrow();
        assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
        assertEquals(customers.findByUsernameIgnoreCase("agent-buyer").orElseThrow().getId(), order.getCustomerId());
        assertEquals("external-1", order.getBuyerRef());
        assertEquals("test@example.org", order.getBuyerEmail());
        assertNull(order.getAddressId());
        assertEquals(new BigDecimal("40.02"), order.getTotalAmount());
        var line = items.findByOrderIdOrderByIdAsc(order.getId()).get(0);
        assertEquals(2, line.getQuantity());
        assertEquals(new BigDecimal("20.01"), line.getUnitPrice());
        var saved = products.findById(product.getId()).orElseThrow();
        assertEquals(3, saved.getStock());
        assertEquals(2, saved.getLockedStock());
    }

    @Test
    void shortageIsAtomicAndRetryable() throws Exception {
        Product second = products.save(new Product("茶", "测试", BigDecimal.TEN, null, 1));
        String body = """
                {"line_items":[{"id":"P-%d","quantity":1},{"id":"P-%d","quantity":2}]}
                """.formatted(product.getId(), second.getId());
        String url = create(body);
        long before = orders.count();
        send(url + "/complete", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STOCK_NOT_ENOUGH"));
        assertEquals(before, orders.count());
        assertEquals(3, products.findById(product.getId()).orElseThrow().availableStock());
        assertEquals(1, products.findById(second.getId()).orElseThrow().availableStock());
        mvc.perform(auth(get(url))).andExpect(jsonPath("$.status").value("in_progress"));
        send(url, body.replace("quantity\":2", "quantity\":1")).andExpect(status().isOk());
        var result = read(send(url + "/complete", "{}").andExpect(status().isOk()));
        var order = orders.findByOrderNo(result.get("order").get("id").asString()).orElseThrow();
        assertEquals(2, items.findByOrderIdOrderByIdAsc(order.getId()).size());
        assertEquals(0, products.findById(second.getId()).orElseThrow().availableStock());
    }

    @Test
    void replayConflictAndCompletedState() throws Exception {
        String url = create(lines(1));
        String key = UUID.randomUUID().toString();
        long before = orders.count();
        var result = read(send(url + "/complete", "{}", key).andExpect(status().isOk()));
        assertEquals(result, read(send(url + "/complete", "{}", key)
                .andExpect(header().string("Idempotent-Replayed", "true"))));
        send(url + "/complete", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.order.id").value(result.get("order").get("id").asString()));
        send(url + "/cancel", "").andExpect(status().isMethodNotAllowed());
        send(url, lines(2)).andExpect(status().isMethodNotAllowed());
        assertEquals(before + 1, orders.count());
    }

    @Test
    void canceledSessionCannotReopen() throws Exception {
        String url = create(lines(1));
        send(url + "/cancel", "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("canceled"));
        send(url + "/complete", "{}").andExpect(status().isMethodNotAllowed());
        send(url, lines(1)).andExpect(status().isMethodNotAllowed());
        mvc.perform(auth(get(url))).andExpect(jsonPath("$.status").value("canceled"));
        assertEquals(3, products.findById(product.getId()).orElseThrow().availableStock());
    }

    @Test
    void invalidAndMissing() throws Exception {
        for (String body : List.of("{", "{}", lines(0), lines(-1), lines(1).replace(":1,", ":1.5,"),
                "{\"line_items\":[]}", lines(1).replaceFirst("\\{", "{\"currency\":\"USD\","))) {
            send(ROOT, body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PARAMS"));
        }
        mvc.perform(auth(get(ROOT + "/missing"))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
        send(ROOT, "{\"cart_id\":\"missing\"}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CART_NOT_FOUND"));
        send(ROOT, lines(1).replace("P-" + product.getId(), "P-999999")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    void credentialsRequiredEvenForCachedPost() throws Exception {
        String key = UUID.randomUUID().toString();
        send(ROOT, lines(1), key).andExpect(status().isCreated());
        mvc.perform(post(ROOT).header("Idempotency-Key", key).header("API-Version", VERSION))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(ROOT).header("Idempotency-Key", key).header("Authorization", "Bearer checkout-test")
                .header("API-Version", "bad")).andExpect(status().isBadRequest());
        mvc.perform(auth(post(ROOT))).andExpect(status().isBadRequest());
        mvc.perform(get(ROOT + "/missing").header("API-Version", VERSION)).andExpect(status().isUnauthorized());
    }

    @Test
    void duplicateProductsCannotBypassStock() throws Exception {
        String url = create("""
                {"line_items":[{"id":"P-%1$d","quantity":2},{"id":"P-%1$d","quantity":2}]}
                """.formatted(product.getId()));
        mvc.perform(auth(get(url))).andExpect(jsonPath("$.line_items[0].quantity").value(4));
        send(url + "/complete", "{}").andExpect(status().isConflict());
    }

    @Test
    void concurrentCompleteCreatesOneOrder() throws Exception {
        String url = create(lines(1));
        race(url, url);
    }

    @Test
    void competingSessionsCannotOversell() throws Exception {
        race(create(lines(2)), create(lines(2)));
    }

    private void race(String first, String second) throws Exception {
        long before = orders.count();
        var pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Integer>> jobs = List.of(
                    () -> send(first + "/complete", "{}").andReturn().getResponse().getStatus(),
                    () -> send(second + "/complete", "{}").andReturn().getResponse().getStatus());
            var results = pool.invokeAll(jobs, 10, TimeUnit.SECONDS);
            var statuses = List.of(results.get(0).get(), results.get(1).get());
            assertEquals(List.of(200, 409), statuses.stream().sorted().toList());
            assertEquals(before + 1, orders.count());
            assertEquals(first.equals(second) ? 1 : 2,
                    products.findById(product.getId()).orElseThrow().getLockedStock());
        } finally {
            pool.shutdownNow();
        }
    }
}

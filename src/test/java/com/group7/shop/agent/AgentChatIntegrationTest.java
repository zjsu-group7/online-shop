package com.group7.shop.agent;

import com.group7.shop.entity.Product;
import com.group7.shop.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 阶段 4 商家智能体 chat 集成测试（迭代 6，负责人：邱圣洁）。
 * <p>覆盖：FAQ 三类命中、非 FAQ 降级兜底（未配置 DeepSeek key 时）、参数校验、
 * Bearer 鉴权 / API-Version / Idempotency-Key 横切、context.product_id 与商品名关联回传、
 * 多轮 history、幂等回放，以及发现文档登记 chat。</p>
 */
@SpringBootTest(properties = {
        "agent.api-key=chat-test-key",
        "agent.public-base-url=https://shop.example.com/",
        "agent.deepseek.api-key=",
        "spring.datasource.url=jdbc:h2:mem:chat-agent;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class AgentChatIntegrationTest {

    private static final String CHAT = "/api/agent/chat";
    private static final String BEARER = "Bearer chat-test-key";
    private static final String VERSION = "2026-11-19";
    private static final String FALLBACK_PREFIX = "抱歉，我暂时无法准确回答这个问题";

    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;

    private Product cup;

    @BeforeEach
    void prepareData() {
        productRepository.deleteAll();
        cup = productRepository.save(new Product(
                "不锈钢保温杯 500ml", "316 不锈钢，保温 12 小时",
                new BigDecimal("89.00"), null, null, 100));
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder req) {
        return req.header("Authorization", BEARER).header("API-Version", VERSION);
    }

    private ResultActions send(String body) throws Exception {
        return mockMvc.perform(auth(post(CHAT))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String body(String question, String contextJson) {
        String q = question == null ? "null" : "\"" + question + "\"";
        String ctx = contextJson == null ? "{}" : contextJson;
        return """
                {"session_id":"s-test","question":%s,"context":%s}
                """.formatted(q, ctx);
    }

    @Test
    @DisplayName("FAQ 定制类命中：直接返回固定话术，不调用大模型")
    void faqCustomizationHit() throws Exception {
        send(body("这个可以刻字定制吗？", "{\"product_id\":\"P-" + cup.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer", containsString("定制")))
                .andExpect(jsonPath("$.answer", containsString("刻字")))
                .andExpect(jsonPath("$.products[0]").value("P-" + cup.getId()));
    }

    @Test
    @DisplayName("FAQ 售后类命中：返回退换货政策话术")
    void faqAfterSaleHit() throws Exception {
        send(body("坏了怎么退货？", "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer", containsString("售后政策")))
                .andExpect(jsonPath("$.answer", containsString("7 天")));
    }

    @Test
    @DisplayName("FAQ 规格类命中：返回规格参数指引话术")
    void faqSpecHit() throws Exception {
        send(body("这个杯子容量多大？", "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer", containsString("规格参数")))
                .andExpect(jsonPath("$.answer", containsString("商品详情页")));
    }

    @Test
    @DisplayName("非 FAQ 问题且未配置 DeepSeek key：降级兜底话术，仍返回 200 不抛 500")
    void nonFaqFallsBackWhenDeepSeekNotConfigured() throws Exception {
        send(body("你们老板是哪里人？", "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer", containsString(FALLBACK_PREFIX)))
                .andExpect(jsonPath("$.products").isArray());
    }

    @Test
    @DisplayName("context.product_id 回传 products；问题文本命中商品名时追加关联商品")
    void productsEchoContextAndMatchByName() throws Exception {
        // 仅 context 指定商品
        send(body("这个能保温多久？", "{\"product_id\":\"P-" + cup.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0]").value("P-" + cup.getId()));

        // 不带 context，问题文本里提到商品名片段「保温杯」→ 自动匹配到商品
        send(body("保温杯能保温多久？", "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products", hasItem("P-" + cup.getId())));
    }

    @Test
    @DisplayName("多轮 history 上下文可被接受，正常返回 200")
    void multiTurnHistoryIsAccepted() throws Exception {
        String ctx = """
                {"product_id":"P-%d","history":[{"role":"user","content":"你好"},{"role":"assistant","content":"你好，请问有什么可以帮您"}]}
                """.formatted(cup.getId());
        send(body("这个能保温多久？", ctx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").isNotEmpty())
                .andExpect(jsonPath("$.products[0]").value("P-" + cup.getId()));
    }

    @Test
    @DisplayName("question 为空：400 INVALID_PARAMS，param 指向 $.question")
    void blankQuestionIsInvalid() throws Exception {
        send(body("   ", "{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.question"));
    }

    @Test
    @DisplayName("缺少 Authorization：401 UNAUTHORIZED")
    void missingBearerIsUnauthorized() throws Exception {
        mockMvc.perform(post(CHAT)
                        .header("API-Version", VERSION)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("你好", "{}")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.param").value("$.headers.Authorization"));
    }

    @Test
    @DisplayName("缺少 API-Version：400 INVALID_PARAMS，param 指向 $.headers.API-Version")
    void missingApiVersionIsRejected() throws Exception {
        mockMvc.perform(post(CHAT)
                        .header("Authorization", BEARER)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("你好", "{}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.headers.API-Version"));
    }

    @Test
    @DisplayName("平台智能体调用不带 Idempotency-Key：chat 仍正常返回 200")
    void chatWithoutIdempotencyKeyIsAccepted() throws Exception {
        // 平台侧测试连接/真实调用 POST /api/agent/chat 时不带 Idempotency-Key（只读咨询，无副作用）
        mockMvc.perform(auth(post(CHAT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("请问这款「不锈钢保温杯 500ml」支持刻字或定制吗？保修和售后政策是什么？",
                                "{\"product_id\":\"P-" + cup.getId() + "\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer", containsString("定制")))
                .andExpect(jsonPath("$.products[0]").value("P-" + cup.getId()));
    }

    @Test
    @DisplayName("相同 Idempotency-Key 重复请求：回放缓存响应并带 Idempotent-Replayed 头")
    void idempotentReplay() throws Exception {
        String key = UUID.randomUUID().toString();
        String reqBody = body("这个可以刻字定制吗？", "{}");
        mockMvc.perform(auth(post(CHAT))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reqBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer", containsString("定制")));

        mockMvc.perform(auth(post(CHAT))
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reqBody))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.answer", containsString("定制")));
    }

    @Test
    @DisplayName("发现文档已登记 chat 能力与端点（匿名可访问）")
    void discoveryDeclaresChat() throws Exception {
        mockMvc.perform(get("/.well-known/acp.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capabilities", hasItem("chat")))
                .andExpect(jsonPath("$.endpoints.chat").value("https://shop.example.com/api/agent/chat"));
    }
}

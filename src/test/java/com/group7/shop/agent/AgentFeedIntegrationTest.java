package com.group7.shop.agent;

import com.group7.shop.common.AgentBusinessException;
import com.group7.shop.common.AgentErrorCode;
import com.group7.shop.common.AgentProductId;
import com.group7.shop.entity.Category;
import com.group7.shop.entity.Product;
import com.group7.shop.entity.ProductImage;
import com.group7.shop.entity.ProductStatus;
import com.group7.shop.repository.CategoryRepository;
import com.group7.shop.repository.ProductImageRepository;
import com.group7.shop.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 阶段 1 商品 feed + Bearer 鉴权集成测试（迭代 6，负责人：李宇轩）。
 * <p>覆盖两条验收主线：鉴权/版本失败必须是协议错误对象；feed 字段、分页、金额「分」、id 口径、图片公网化都要真实。</p>
 *
 * @author 李宇轩
 */
@SpringBootTest(properties = {
        "agent.api-key=test-agent-key",
        "agent.public-base-url=https://shop.example.com/"
})
@AutoConfigureMockMvc
class AgentFeedIntegrationTest {

    private static final String FEED = "/api/agent/feed";
    private static final String BEARER = "Bearer test-agent-key";
    private static final String API_VERSION = "2026-11-19";

    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductImageRepository imageRepository;
    @Autowired private CategoryRepository categoryRepository;

    private Long categoryId;

    @BeforeEach
    void prepareData() {
        imageRepository.deleteAll();
        productRepository.deleteAll();
        categoryRepository.deleteAll();

        Category root = categoryRepository.save(new Category("水具", null, 0));
        categoryId = categoryRepository.save(new Category("保温杯", root.getId(), 0)).getId();
    }

    @Test
    @DisplayName("缺少 Authorization：401，返回协议错误对象而非 Web 包装")
    void missingBearerIsUnauthorized() throws Exception {
        mockMvc.perform(get(FEED).header("API-Version", API_VERSION))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value("invalid_request"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.param").value("$.headers.Authorization"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("只带 Web 的 X-Token：仍是 401，两套凭证互不通用")
    void webTokenIsNotAcceptedForAgentApi() throws Exception {
        mockMvc.perform(get(FEED)
                        .header("API-Version", API_VERSION)
                        .header("X-Token", "some-seller-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("Bearer 正确但 API-Version 缺失：400 INVALID_PARAMS")
    void missingApiVersionIsRejected() throws Exception {
        mockMvc.perform(get(FEED).header("Authorization", BEARER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.headers.API-Version"));
    }

    @Test
    @DisplayName("feed 返回在售商品：id 为 P-{id}、金额为分、库存扣掉锁定、图片为公网 https 绝对地址")
    void feedReturnsProtocolFields() throws Exception {
        Product cup = productRepository.save(new Product(
                "不锈钢保温杯 500ml", "<p>316 不锈钢，<b>保温 12 小时</b></p>",
                new BigDecimal("89.00"), null, categoryId, 120));
        cup.setLockedStock(3);
        productRepository.save(cup);
        imageRepository.save(new ProductImage(cup.getId(), "/uploads/cup.jpg", 0));

        mockMvc.perform(get(FEED)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.products[0].id").value("P-" + cup.getId()))
                .andExpect(jsonPath("$.products[0].sku").value("SKU-" + cup.getId()))
                .andExpect(jsonPath("$.products[0].name").value("不锈钢保温杯 500ml"))
                .andExpect(jsonPath("$.products[0].price").value(8900))
                .andExpect(jsonPath("$.products[0].stock").value(117))
                .andExpect(jsonPath("$.products[0].category").value("保温杯"))
                .andExpect(jsonPath("$.products[0].description").value("316 不锈钢，保温 12 小时"))
                .andExpect(jsonPath("$.products[0].images[0]").value("https://shop.example.com/uploads/cup.jpg"))
                .andExpect(jsonPath("$.products[0].attributes.category_id").value(categoryId.intValue()))
                .andExpect(jsonPath("$.products[0].created_at").isNotEmpty())
                .andExpect(jsonPath("$.products[0].updated_at").isNotEmpty());
    }

    @Test
    @DisplayName("无图商品回退占位图，冻结/下架商品不进 feed")
    void offlineAndFrozenProductsAreHidden() throws Exception {
        productRepository.save(new Product("在售款", "描述", new BigDecimal("10.00"), null, categoryId, 5));
        Product frozen = productRepository.save(new Product("冻结款", "描述", new BigDecimal("20.00"), null, categoryId, 5));
        frozen.setStatus(ProductStatus.FROZEN);
        productRepository.save(frozen);
        Product offShelf = productRepository.save(new Product("下架款", "描述", new BigDecimal("30.00"), null, categoryId, 5));
        offShelf.setStatus(ProductStatus.OFF_SHELF);
        productRepository.save(offShelf);

        mockMvc.perform(get(FEED)
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.products[0].name").value("在售款"))
                .andExpect(jsonPath("$.products[0].images[0]").value("https://shop.example.com/placeholder.png"));
    }

    @Test
    @DisplayName("size 超过上限按 100 截断，page 非法报 400 协议错误对象")
    void paginationEdgeCases() throws Exception {
        mockMvc.perform(get(FEED)
                        .param("size", "200")
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));

        mockMvc.perform(get(FEED)
                        .param("page", "abc")
                        .header("Authorization", BEARER)
                        .header("API-Version", API_VERSION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.query.page"));
    }

    @Test
    @DisplayName("发现文档匿名可访问，endpoints 带公网地址")
    void discoveryDocumentIsPublic() throws Exception {
        mockMvc.perform(get("/.well-known/acp.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.protocol.name").value("acp"))
                .andExpect(jsonPath("$.protocol.version").value(API_VERSION))
                .andExpect(jsonPath("$.transports[0].base_url").value("https://shop.example.com"))
                .andExpect(jsonPath("$.endpoints.feed").value("https://shop.example.com/api/agent/feed"))
                .andExpect(jsonPath("$.authentication.type").value("bearer"));
    }

    @Test
    @DisplayName("商品 id 编解码：P-{id} 可正反向还原，非法 id 报 PRODUCT_NOT_FOUND")
    void productIdRoundTrip() {
        String agentId = AgentProductId.encode(1002L);
        assertEquals("P-1002", agentId);
        assertEquals("SKU-1002", AgentProductId.encodeSku(1002L));
        assertEquals(1002L, AgentProductId.decode(agentId, "line_items[0].id"));
        assertEquals(1002L, AgentProductId.decode("p-1002", "line_items[0].id"));

        AgentBusinessException ex = assertThrows(AgentBusinessException.class,
                () -> AgentProductId.decode("1002", "line_items[0].id"));
        assertEquals(AgentErrorCode.PRODUCT_NOT_FOUND, ex.getErrorCode());
        assertEquals("line_items[0].id", ex.getParam());
    }
}

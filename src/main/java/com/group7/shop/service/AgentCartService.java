package com.group7.shop.service;

import com.group7.shop.common.AgentBusinessException;
import com.group7.shop.common.AgentErrorCode;
import com.group7.shop.common.AgentProductId;
import com.group7.shop.common.MoneyUtils;
import com.group7.shop.dto.AgentBuyerRequest;
import com.group7.shop.dto.AgentBuyerView;
import com.group7.shop.dto.AgentCartCreateRequest;
import com.group7.shop.dto.AgentCartItemView;
import com.group7.shop.dto.AgentCartLineRequest;
import com.group7.shop.dto.AgentCartLineView;
import com.group7.shop.dto.AgentCartUpdateRequest;
import com.group7.shop.dto.AgentCartView;
import com.group7.shop.dto.AgentTotalView;
import com.group7.shop.entity.AgentCart;
import com.group7.shop.entity.Product;
import com.group7.shop.repository.AgentCartRepository;
import com.group7.shop.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 智能体购物车（阶段 2，负责人：华天遥）。
 *
 * <p>口径对齐《接口设计》§12.5：</p>
 * <ul>
 *   <li>Cart 是结算前购物篮，不查库存、不扣库存、不触发支付；金额只是服务端估算。</li>
 *   <li>line_items 只上传协议商品 id 与数量；名称与单价一律从本组商品表读取。</li>
 *   <li>PUT 为全量替换；重复商品 id 合并数量，避免一个 Cart 出现同商品多行。</li>
 *   <li>不存在 / 已过期 / 已取消统一返回 CART_NOT_FOUND。</li>
 * </ul>
 *
 * <p>数据库 line_items 列存紧凑 JSON：[{"id":"P-1","quantity":2}]。
 * 项目当前未引入 Jackson databind，故这里用受控格式手工序列化 / 解析；
 * 对 agent 的响应仍由 Spring MVC 正常输出 snake_case JSON。</p>
 */
@Service
public class AgentCartService {

    private static final DateTimeFormatter ISO_UTC = DateTimeFormatter.ISO_INSTANT;
    private static final Duration CART_TTL = Duration.ofHours(24);
    private static final String CURRENCY_CNY = "CNY";
    private static final String STATUS_ACTIVE = "active";
    private static final String STATUS_CANCELED = "canceled";
    private static final Pattern STORED_LINE_PATTERN =
            Pattern.compile("\\{\"id\":\"([^\"]+)\",\"quantity\":(\\d+)\\}");

    private final AgentCartRepository cartRepository;
    private final ProductRepository productRepository;
    private final String publicBaseUrl;

    public AgentCartService(AgentCartRepository cartRepository,
                            ProductRepository productRepository,
                            @Value("${agent.public-base-url:http://localhost:8080}") String publicBaseUrl) {
        this.cartRepository = cartRepository;
        this.productRepository = productRepository;
        this.publicBaseUrl = publicBaseUrl == null || publicBaseUrl.isBlank()
                ? "http://localhost:8080"
                : publicBaseUrl.replaceAll("/+$", "");
    }

    /** POST /carts：创建 Cart，有效期默认 24h。 */
    @Transactional
    public AgentCartView create(AgentCartCreateRequest request) {
        List<StoredLine> lines = normalize(request == null ? null : request.lineItems());
        String id = "cart-" + UUID.randomUUID();
        Instant now = Instant.now();
        AgentCart cart = new AgentCart(
                id,
                toLineJson(lines),
                normalizeEmail(request == null ? null : request.buyer()),
                CURRENCY_CNY,
                toTotalsJson(calculateTotals(hydrate(lines))),
                publicBaseUrl + "/carts/" + id,
                now.plus(CART_TTL),
                STATUS_ACTIVE);
        return toView(cartRepository.save(cart));
    }

    /** GET /carts/{id}：返回完整 Cart；不存在、过期、取消均为 404。 */
    @Transactional(readOnly = true)
    public AgentCartView get(String id) {
        return toView(activeCart(id));
    }

    /** PUT /carts/{id}：line_items 全量替换，价格按当前商品重新估算。 */
    @Transactional
    public AgentCartView replace(String id, AgentCartUpdateRequest request) {
        AgentCart cart = activeCart(id);
        List<StoredLine> lines = normalize(request == null ? null : request.lineItems());
        cart.setLineItems(toLineJson(lines));
        cart.setTotals(toTotalsJson(calculateTotals(hydrate(lines))));
        return toView(cartRepository.save(cart));
    }

    /** POST /carts/{id}/cancel：取消后返回最终 Cart 快照；再次访问一律 404。 */
    @Transactional
    public AgentCartView cancel(String id) {
        AgentCart cart = activeCart(id);
        cart.setStatus(STATUS_CANCELED);
        return toView(cartRepository.save(cart));
    }

    /* ---------- 校验与水合 ---------- */

    private AgentCart activeCart(String id) {
        AgentCart cart = cartRepository.findById(id).orElseThrow(this::cartNotFound);
        if (!STATUS_ACTIVE.equals(cart.getStatus())
                || cart.getExpiresAt() == null
                || !cart.getExpiresAt().isAfter(Instant.now())) {
            throw cartNotFound();
        }
        return cart;
    }

    private AgentBusinessException cartNotFound() {
        return new AgentBusinessException(
                AgentErrorCode.CART_NOT_FOUND,
                "购物车不存在、已过期或已取消",
                "$.path.id");
    }

    /** 请求行 → 规范化存储行：校验数量、解析商品 id、验证商品存在、同商品合并数量。 */
    private List<StoredLine> normalize(List<AgentCartLineRequest> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new AgentBusinessException(
                    AgentErrorCode.INVALID_PARAMS,
                    "line_items 不能为空",
                    "$.line_items");
        }
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        Map<Long, String> params = new LinkedHashMap<>();
        for (int i = 0; i < requested.size(); i++) {
            AgentCartLineRequest line = requested.get(i);
            if (line == null) {
                throw new AgentBusinessException(
                        AgentErrorCode.INVALID_PARAMS,
                        "line_items[" + i + "] 不能为空",
                        "$.line_items[" + i + "]");
            }
            int quantity = line.quantityOrOne();
            if (quantity < 1) {
                throw new AgentBusinessException(
                        AgentErrorCode.INVALID_PARAMS,
                        "quantity 必须是不小于 1 的整数",
                        "$.line_items[" + i + "].quantity");
            }
            String param = "$.line_items[" + i + "].id";
            Long productId = AgentProductId.decode(line.id(), param);
            params.putIfAbsent(productId, param);
            quantities.merge(productId, quantity, Integer::sum);
        }

        Map<Long, Product> products = load(quantities.keySet());
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            if (!products.containsKey(entry.getKey())) {
                throw new AgentBusinessException(
                        AgentErrorCode.PRODUCT_NOT_FOUND,
                        "商品不存在：" + AgentProductId.encode(entry.getKey()),
                        params.get(entry.getKey()));
            }
        }
        List<StoredLine> lines = new ArrayList<>();
        quantities.forEach((productId, quantity) ->
                lines.add(new StoredLine(AgentProductId.encode(productId), quantity)));
        return lines;
    }

    /** 存储行 → 响应行：按当前商品表取名称与单价，金额统一转「分」。 */
    private List<AgentCartLineView> hydrate(List<StoredLine> stored) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (StoredLine line : stored) {
            Long productId = AgentProductId.decode(line.id(), "$.line_items.id");
            quantities.merge(productId, line.quantity(), Integer::sum);
        }
        Map<Long, Product> products = load(quantities.keySet());
        List<AgentCartLineView> lines = new ArrayList<>();
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            Product product = products.get(entry.getKey());
            if (product == null) {
                throw new AgentBusinessException(
                        AgentErrorCode.PRODUCT_NOT_FOUND,
                        "商品不存在：" + AgentProductId.encode(entry.getKey()),
                        "$.line_items.id");
            }
            String protocolId = AgentProductId.encode(entry.getKey());
            long unitAmount = MoneyUtils.yuanToFen(product.getPrice());
            lines.add(new AgentCartLineView(
                    protocolId,
                    new AgentCartItemView(protocolId, product.getName(), unitAmount),
                    entry.getValue(),
                    List.of(AgentTotalView.subtotal(unitAmount * entry.getValue()))));
        }
        return lines;
    }

    private Map<Long, Product> load(Iterable<Long> ids) {
        return productRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Product::getId, product -> product));
    }

    private List<AgentTotalView> calculateTotals(List<AgentCartLineView> lines) {
        long total = 0L;
        for (AgentCartLineView line : lines) {
            for (AgentTotalView itemTotal : line.totals()) {
                if ("subtotal".equals(itemTotal.type())) {
                    total += itemTotal.amount();
                }
            }
        }
        return List.of(AgentTotalView.subtotal(total), AgentTotalView.total(total));
    }

    private String normalizeEmail(AgentBuyerRequest buyer) {
        if (buyer == null || buyer.email() == null) {
            return null;
        }
        String email = buyer.email().trim();
        return email.isEmpty() ? null : email;
    }

    private AgentCartView toView(AgentCart cart) {
        List<AgentCartLineView> lines = hydrate(parseStoredLines(cart.getLineItems()));
        return new AgentCartView(
                cart.getId(),
                lines,
                new AgentBuyerView(null, null, cart.getBuyerEmail(), null),
                cart.getCurrency(),
                calculateTotals(lines),
                cart.getContinueUrl(),
                cart.getExpiresAt() == null ? null : ISO_UTC.format(cart.getExpiresAt()));
    }

    /* ---------- 受控 JSON 序列化 ---------- */

    private String toLineJson(List<StoredLine> lines) {
        return lines.stream()
                .map(line -> "{\"id\":\"" + escape(line.id()) + "\",\"quantity\":"
                        + line.quantity() + "}")
                .collect(Collectors.joining(",", "[", "]"));
    }

    private String toTotalsJson(List<AgentTotalView> totals) {
        return totals.stream()
                .map(total -> "{\"type\":\"" + escape(total.type()) + "\",\"amount\":"
                        + total.amount() + "}")
                .collect(Collectors.joining(",", "[", "]"));
    }

    private List<StoredLine> parseStoredLines(String json) {
        if (json == null || json.isBlank()) {
            throw internalJsonError();
        }
        String compact = json.replaceAll("\\s", "");
        if ("[]".equals(compact)) {
            return List.of();
        }
        Matcher matcher = STORED_LINE_PATTERN.matcher(compact);
        List<StoredLine> lines = new ArrayList<>();
        while (matcher.find()) {
            try {
                lines.add(new StoredLine(unescape(matcher.group(1)), Integer.parseInt(matcher.group(2))));
            } catch (NumberFormatException ex) {
                throw internalJsonError();
            }
        }
        if (lines.isEmpty()) {
            throw internalJsonError();
        }
        return lines;
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String unescape(String value) {
        return value.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static AgentBusinessException internalJsonError() {
        return new AgentBusinessException(
                AgentErrorCode.INTERNAL_ERROR,
                "购物车数据格式错误",
                null);
    }

    private record StoredLine(String id, int quantity) {
    }
}

package com.group7.shop.service;

import com.group7.shop.common.AgentBusinessException;
import com.group7.shop.common.AgentErrorCode;
import com.group7.shop.common.AgentProductId;
import com.group7.shop.common.MoneyUtils;
import com.group7.shop.dto.AgentFeedItem;
import com.group7.shop.dto.AgentFeedResponse;
import com.group7.shop.entity.Category;
import com.group7.shop.entity.Product;
import com.group7.shop.entity.ProductImage;
import com.group7.shop.entity.ProductStatus;
import com.group7.shop.repository.CategoryRepository;
import com.group7.shop.repository.ProductImageRepository;
import com.group7.shop.repository.ProductRepository;
import jakarta.persistence.criteria.Predicate;
import org.jsoup.Jsoup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 商品 feed 查询（迭代 6 阶段 1，负责人：李宇轩）。
 * <p>只读、不改任何状态：查在售商品 → 转「分」→ 拼公网图片 → 补类别名与结构化属性。
 * 价格一律走 {@link MoneyUtils#yuanToFen}，不使用浮点；商品 id 一律走 {@link AgentProductId#encode}。</p>
 *
 * @author 李宇轩
 */
@Service
public class AgentFeedService {

    /** 协议默认每页 50 条。 */
    static final int DEFAULT_SIZE = 50;
    /** 协议每页条数上限。 */
    static final int MAX_SIZE = 100;

    private static final String PLACEHOLDER_IMAGE = "/placeholder.png";
    private static final DateTimeFormatter ISO_UTC = DateTimeFormatter.ISO_INSTANT;

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final CategoryRepository categoryRepository;
    private final String publicBaseUrl;

    public AgentFeedService(ProductRepository productRepository,
                            ProductImageRepository productImageRepository,
                            CategoryRepository categoryRepository,
                            @Value("${agent.public-base-url:http://localhost:8080}") String publicBaseUrl) {
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.categoryRepository = categoryRepository;
        this.publicBaseUrl = trimTrailingSlash(publicBaseUrl);
    }

    /**
     * 分页查询在售商品。参数以原始字符串接收、在此解析：agent 接口的错误体必须是协议对象，
     * 而全局异常处理对类型转换失败返回的是 Web 的 {@code {code,message,data}}，故不让 Spring 直接绑定 int。
     */
    @Transactional(readOnly = true)
    public AgentFeedResponse feed(String rawPage, String rawSize) {
        int page = parsePage(rawPage);
        int size = parseSize(rawSize);

        PageRequest pageable = PageRequest.of(page - 1, size,
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<Product> result = productRepository.findAll(onSaleOnly(), pageable);

        List<Product> products = result.getContent();
        Map<Long, String> categoryNames = categoryNamesById();
        Map<Long, List<String>> imagesByProduct = imagesByProductId();

        List<AgentFeedItem> items = products.stream()
                .map(product -> toItem(product, categoryNames, imagesByProduct))
                .toList();
        return new AgentFeedResponse(page, size, result.getTotalElements(), items);
    }

    private AgentFeedItem toItem(Product product,
                                 Map<Long, String> categoryNames,
                                 Map<Long, List<String>> imagesByProduct) {
        Long productId = product.getId();
        Map<String, Object> attributes = new LinkedHashMap<>();
        if (product.getCategoryId() != null) {
            attributes.put("category_id", product.getCategoryId());
        }
        return new AgentFeedItem(
                AgentProductId.encode(productId),
                AgentProductId.encodeSku(productId),
                product.getName(),
                MoneyUtils.yuanToFen(product.getPrice()),
                product.availableStock(),
                categoryNames.get(product.getCategoryId()),
                plainText(product.getDescription()),
                publicImages(imagesByProduct.get(productId)),
                attributes,
                formatInstant(product.getCreatedAt()),
                formatInstant(latestUpdate(product))
        );
    }

    private Specification<Product> onSaleOnly() {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get("status"), ProductStatus.ON_SALE));
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    /** 类别数量级很小，一次取全表做字典，避免逐条查询造成 N+1。 */
    private Map<Long, String> categoryNamesById() {
        Map<Long, String> names = new HashMap<>();
        for (Category category : categoryRepository.findAll()) {
            names.put(category.getId(), category.getName());
        }
        return names;
    }

    /** 商品图同样一次取全表再分组：feed 单页最多 100 条，逐条查库会变成 100 次往返。 */
    private Map<Long, List<String>> imagesByProductId() {
        return productImageRepository.findAll().stream()
                .collect(Collectors.groupingBy(
                        ProductImage::getProductId,
                        LinkedHashMap::new,
                        Collectors.mapping(ProductImage::getUrl, Collectors.toList())));
    }

    /**
     * 图片必须是公网 https 绝对地址，智能体才能取图；库存里存的是 {@code /uploads/xxx.jpg} 相对路径，
     * 用 {@code agent.public-base-url} 拼前缀（评审当天填 Cloudflare Tunnel 地址）。无图回退占位图。
     */
    private List<String> publicImages(List<String> storedUrls) {
        if (storedUrls == null || storedUrls.isEmpty()) {
            return List.of(publicBaseUrl + PLACEHOLDER_IMAGE);
        }
        return storedUrls.stream().map(this::toPublicUrl).toList();
    }

    private String toPublicUrl(String storedUrl) {
        if (storedUrl == null || storedUrl.isBlank()) {
            return publicBaseUrl + PLACEHOLDER_IMAGE;
        }
        String value = storedUrl.trim();
        if (value.startsWith("http://") || value.startsWith("https://")) {
            return value;
        }
        return publicBaseUrl + (value.startsWith("/") ? value : "/" + value);
    }

    /** 商品描述是服务端白名单过滤后的富文本；喂给智能体前去掉标签，避免它读到 {@code <p>} 之类的噪声。 */
    private String plainText(String description) {
        if (description == null || description.isBlank()) {
            return "";
        }
        return Jsoup.parse(description).text();
    }

    /**
     * 协议要 {@code created_at}/{@code updated_at}，但商品表没有独立的更新时间字段：
     * 取 {@code createdAt} 与 {@code lastTradeFailedAt}（交易失败后恢复在售时会写入）的较大值。
     */
    private Instant latestUpdate(Product product) {
        Instant created = product.getCreatedAt();
        Instant failedAt = product.getLastTradeFailedAt();
        if (created == null) {
            return failedAt;
        }
        return failedAt != null && failedAt.isAfter(created) ? failedAt : created;
    }

    private String formatInstant(Instant instant) {
        return instant == null ? null : ISO_UTC.format(instant);
    }

    private int parsePage(String rawPage) {
        if (rawPage == null || rawPage.isBlank()) {
            return 1;
        }
        try {
            int page = Integer.parseInt(rawPage.trim());
            if (page >= 1) {
                return page;
            }
        } catch (NumberFormatException ignored) {
            // 落到下面统一报参数错误
        }
        throw new AgentBusinessException(AgentErrorCode.INVALID_PARAMS, "page 必须是不小于 1 的整数", "$.query.page");
    }

    /** 超过上限按 100 截断而不是报错：智能体「多要几条」不该让整次发现失败。 */
    private int parseSize(String rawSize) {
        if (rawSize == null || rawSize.isBlank()) {
            return DEFAULT_SIZE;
        }
        try {
            int size = Integer.parseInt(rawSize.trim());
            if (size >= 1) {
                return Math.min(size, MAX_SIZE);
            }
        } catch (NumberFormatException ignored) {
            // 落到下面统一报参数错误
        }
        throw new AgentBusinessException(AgentErrorCode.INVALID_PARAMS, "size 必须是不小于 1 的整数", "$.query.size");
    }

    private String trimTrailingSlash(String baseUrl) {
        String value = baseUrl == null || baseUrl.isBlank() ? "http://localhost:8080" : baseUrl.trim();
        String lower = value.toLowerCase(Locale.ROOT);
        while (value.endsWith("/") && !lower.equals("https://") && !lower.equals("http://")) {
            value = value.substring(0, value.length() - 1);
            lower = value.toLowerCase(Locale.ROOT);
        }
        return value;
    }
}

package com.group7.shop.service;

import com.group7.shop.common.AgentBusinessException;
import com.group7.shop.common.AgentErrorCode;
import com.group7.shop.dto.AgentChatRequest;
import com.group7.shop.dto.AgentChatResponse;
import com.group7.shop.entity.Product;
import com.group7.shop.entity.ProductStatus;
import com.group7.shop.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 商家智能体 chat 业务编排（迭代 6 阶段 4，邱圣洁）。
 * 流程：参数校验 → 商品匹配（P-{id}） → FAQ 优先命中 → DeepSeek 生成（失败降级兜底）。
 * 不依赖任何 agent 业务表，可独立并行开工。
 */
@Service
public class AgentChatService {

    private static final int MAX_RELATED_PRODUCTS = 5;
    private static final int MAX_HISTORY = 10;

    private static final String SYSTEM_PROMPT = """
            你是本商城的商家智能体，用简洁、专业的中文回答买家关于商品定制、售后政策、规格参数等咨询。
            只回答与购物相关的问题；不知道就如实说明，引导买家查看商品详情或联系卖家，不要编造商品信息。
            """;

    private static final String FALLBACK_ANSWER =
            "抱歉，我暂时无法准确回答这个问题。您可以查看商品详情页获取更多信息，或直接联系卖家咨询。";

    private final DeepSeekClient deepSeekClient;
    private final AgentFaqKnowledgeBase faq;
    private final ProductRepository productRepository;

    public AgentChatService(DeepSeekClient deepSeekClient,
                            AgentFaqKnowledgeBase faq,
                            ProductRepository productRepository) {
        this.deepSeekClient = deepSeekClient;
        this.faq = faq;
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public AgentChatResponse chat(AgentChatRequest request) {
        if (request == null || request.question() == null || request.question().isBlank()) {
            throw new AgentBusinessException(AgentErrorCode.INVALID_PARAMS,
                    "question 不能为空", "$.question");
        }
        String question = request.question().trim();
        List<String> products = new ArrayList<>();
        // 协议 §6：响应 products 应回传 context 中的当前咨询商品
        Long ctxId = extractContextProductId(request.context());
        if (ctxId != null) {
            products.add("P-" + ctxId);
        }
        // 问题文本匹配到的关联商品（去重追加）
        for (String p : matchRelatedProducts(question)) {
            if (!products.contains(p)) {
                products.add(p);
            }
        }

        String answer = faq.match(question).orElseGet(() -> generateAnswer(question, request.context()));
        return new AgentChatResponse(answer, products);
    }

    private String generateAnswer(String question, Map<String, Object> context) {
        try {
            List<DeepSeekClient.Message> messages = buildMessages(question, context);
            String generated = deepSeekClient.complete(messages);
            return (generated == null || generated.isBlank()) ? FALLBACK_ANSWER : generated;
        } catch (Exception ex) {
            // DeepSeek 未配置 / 超时 / 异常 → 降级兜底，不让买家看到 500
            return FALLBACK_ANSWER;
        }
    }

    /**
     * 构造发给大模型的消息：system（含当前商品背景） → 历史对话 → 当前问题。
     * context 含 product_id（P-{id} 或纯数字）与历史对话（协议 §6 字段名 history，元素 {role,content}）。
     * 兼容 messages/conversation 别名；缺失则忽略，不影响基本问答。
     */
    private List<DeepSeekClient.Message> buildMessages(String question, Map<String, Object> context) {
        List<DeepSeekClient.Message> messages = new ArrayList<>();
        messages.add(new DeepSeekClient.Message("system", SYSTEM_PROMPT + buildProductHint(context)));
        messages.addAll(parseHistory(context));
        messages.add(new DeepSeekClient.Message("user", question));
        return messages;
    }

    private String buildProductHint(Map<String, Object> context) {
        Long productId = extractContextProductId(context);
        if (productId == null) {
            return "";
        }
        return productRepository.findById(productId)
                .map(p -> "\n【当前咨询商品】" + p.getName()
                        + (p.getDescription() != null && !p.getDescription().isBlank()
                                ? "；描述：" + p.getDescription() : "")
                        + "；价格：" + p.getPrice() + "元")
                .orElse("");
    }

    private Long extractProductId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim();
        if (s.toLowerCase(Locale.ROOT).startsWith("p-")) {
            s = s.substring(2);
        }
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 从 context 取 product_id（兼容 productId 驼峰），返回数字 id；P-{id} 会去掉前缀。 */
    private Long extractContextProductId(Map<String, Object> context) {
        if (context == null) {
            return null;
        }
        Object raw = context.get("product_id");
        if (raw == null) {
            raw = context.get("productId");
        }
        return raw == null ? null : extractProductId(raw.toString());
    }

    private List<DeepSeekClient.Message> parseHistory(Map<String, Object> context) {
        List<DeepSeekClient.Message> history = new ArrayList<>();
        if (context == null) {
            return history;
        }
        // 协议 §6 契约字段为 history；兼容 messages / conversation 别名
        Object raw = context.get("history");
        if (raw == null) {
            raw = context.get("messages");
        }
        if (raw == null) {
            raw = context.get("conversation");
        }
        if (!(raw instanceof List<?> list)) {
            return history;
        }
        // 只取最近 MAX_HISTORY 条，避免上下文过长撑爆 token
        int start = Math.max(0, list.size() - MAX_HISTORY);
        for (int i = start; i < list.size(); i++) {
            Object item = list.get(i);
            if (!(item instanceof Map<?, ?> m)) {
                continue;
            }
            Object role = m.get("role");
            Object content = m.get("content");
            if (role != null && content != null) {
                history.add(new DeepSeekClient.Message(role.toString(), content.toString()));
            }
        }
        return history;
    }

    /**
     * 匹配在售商品：问题中提及商品名（完整或 2 字片段重叠）即视为关联，返回 P-{id}，最多 5 个。
     * 纯咨询问题匹配不到时返回空列表。
     */
    private List<String> matchRelatedProducts(String question) {
        List<String> result = new ArrayList<>();
        if (question == null || question.isBlank()) {
            return result;
        }
        String q = question.toLowerCase(Locale.ROOT);
        List<Product> onSale = productRepository.findByStatusInOrderByCreatedAtDesc(
                List.of(ProductStatus.ON_SALE));
        for (Product p : onSale) {
            if (result.size() >= MAX_RELATED_PRODUCTS) {
                break;
            }
            if (isMentioned(p.getName(), q)) {
                result.add("P-" + p.getId());
            }
        }
        return result;
    }

    private boolean isMentioned(String name, String q) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        if (q.contains(n) || n.contains(q)) {
            return true;
        }
        // 商品名任意 2 字片段出现在问题中即认为相关
        for (int i = 0; i + 2 <= n.length(); i++) {
            String gram = n.substring(i, i + 2).trim();
            if (gram.length() >= 2 && q.contains(gram)) {
                return true;
            }
        }
        return false;
    }
}

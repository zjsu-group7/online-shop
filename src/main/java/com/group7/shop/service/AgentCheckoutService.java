package com.group7.shop.service;

import com.group7.shop.common.AgentBusinessException;
import com.group7.shop.common.AgentProductId;
import com.group7.shop.common.MoneyUtils;
import com.group7.shop.common.PasswordHasher;
import com.group7.shop.dto.AgentCartView;
import com.group7.shop.dto.AgentCheckoutRequest;
import com.group7.shop.dto.AgentCheckoutView;
import com.group7.shop.dto.AgentCheckoutView.*;
import com.group7.shop.entity.AgentCheckoutSession;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.Order;
import com.group7.shop.entity.Product;
import com.group7.shop.entity.ProductStatus;
import com.group7.shop.entity.ShippingAddress;
import com.group7.shop.repository.CustomerRepository;
import com.group7.shop.repository.ProductRepository;
import com.group7.shop.repository.ShippingAddressRepository;
import com.group7.shop.service.OrderService.CheckoutLine;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.group7.shop.common.AgentErrorCode.*;

@Service
@Transactional
public class AgentCheckoutService {
    private final EntityManager db;
    private final ObjectMapper json;
    private final AgentCartService carts;
    private final ProductRepository products;
    private final CustomerRepository customers;
    private final ShippingAddressRepository addresses;
    private final OrderService orders;
    private final String base;

    public AgentCheckoutService(EntityManager db, ObjectMapper json, AgentCartService carts,
                                ProductRepository products, CustomerRepository customers,
                                ShippingAddressRepository addresses, OrderService orders,
                                @Value("${agent.public-base-url:http://localhost:8080}") String base) {
        this.db = db;
        this.json = json;
        this.carts = carts;
        this.products = products;
        this.customers = customers;
        this.addresses = addresses;
        this.orders = orders;
        this.base = base.replaceAll("/+$", "");
    }

    public AgentCheckoutView create(AgentCheckoutRequest request) {
        var session = new AgentCheckoutSession("cs-" + UUID.randomUUID(), "in_progress", "CNY", null, null, "[]");
        replace(session, request);
        db.persist(session);
        return view(session);
    }

    @Transactional(readOnly = true)
    public AgentCheckoutView get(String id) {
        return view(find(id, LockModeType.NONE));
    }

    public AgentCheckoutView update(String id, AgentCheckoutRequest request) {
        var session = active(id, false);
        replace(session, request);
        return view(session);
    }

    public AgentCheckoutView cancel(String id) {
        var session = active(id, false);
        session.setStatus("canceled");
        return view(session);
    }

    public AgentCheckoutView complete(String id, AgentCheckoutRequest request) {
        var session = active(id, true);
        if (request != null) {
            if (request.lineItems() != null || request.cartId() != null) {
                throw invalid("请先更新会话再提交", "$.line_items");
            }
            buyer(session, request);
        }
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (Line line : lines(session)) {
            quantities.put(AgentProductId.decode(line.id(), "$.line_items"), line.quantity());
        }
        // 所有商品按同一顺序加行锁，整单校验后再变更锁定库存。
        Map<Long, Product> locked = new LinkedHashMap<>();
        for (Long productId : quantities.keySet().stream().sorted().toList()) {
            Product product = products.findByIdForUpdate(productId).orElse(null);
            if (product == null || product.getStatus() != ProductStatus.ON_SALE
                    || product.availableStock() < quantities.get(productId)) {
                throw new AgentBusinessException(STOCK_NOT_ENOUGH,
                        AgentProductId.encode(productId) + " 已下架或库存不足", "$.line_items");
            }
            locked.put(productId, product);
        }
        List<CheckoutLine> items = new ArrayList<>();
        quantities.forEach((key, count) -> items.add(new CheckoutLine(locked.get(key), count)));
        snapshot(session, items);

        // Agent+ 补充澄清：buyer.phone 隐形注册
        Customer customer = resolveCustomer(request);

        // Agent+ 补充澄清：complete 请求可选 shipping_address
        if (request != null && request.shippingAddress() != null) {
            saveShippingAddress(customer, request.shippingAddress());
        }

        items.forEach(item -> item.product().deductStock(item.quantity()));
        Order order = orders.checkout(customer, null, items);
        order.setBuyerRef(session.getBuyerRef());
        order.setBuyerEmail(session.getBuyerEmail());
        order.setAgentOrder(Boolean.TRUE);
        session.setOrderId(order.getId());
        session.setStatus("completed");
        return view(session);
    }

    /**
     * Agent+ 补充澄清：智能体下单 buyer.phone 隐形注册
     * —— 按手机号查 Customer，有则用，没有则自动创建（username=phone，随机密码），
     *    都没有就兜底用系统预置 agent-buyer。
     */
    private Customer resolveCustomer(AgentCheckoutRequest request) {
        String phone = null;
        if (request != null && request.buyer() != null && request.buyer().phone() != null) {
            phone = request.buyer().phone().trim();
        }
        if (phone != null && !phone.isEmpty()) {
            final String finalPhone = phone;
            return customers.findByPhone(finalPhone)
                    .orElseGet(() -> {
                        String salt = PasswordHasher.generateSalt();
                        String raw = UUID.randomUUID().toString();
                        Customer c = new Customer(finalPhone, salt,
                                salt + ":" + PasswordHasher.hash(salt, raw),
                                finalPhone, null);
                        return customers.save(c);
                    });
        }
        return customers.findByUsernameIgnoreCase(AgentBuyerInitializer.AGENT_BUYER_USERNAME)
                .orElseThrow(() -> new AgentBusinessException(INTERNAL_ERROR, "未初始化智能体账号"));
    }

    /** 把完整地址字符串拆成「省/市/区/详细」四段存库。 */
    private void saveShippingAddress(Customer customer, AgentCheckoutRequest.ShippingAddress src) {
        String full = src.address() == null ? "" : src.address().trim();
        String province = splitAddr(full, 0);
        String city     = splitAddr(full, 1);
        String district = splitAddr(full, 2);
        String detail   = splitAddr(full, 3);
        addresses.save(new ShippingAddress(
                customer.getId(),
                src.recipient() != null ? src.recipient() : customer.getUsername(),
                src.phone() != null ? src.phone() : customer.getPhone(),
                province, city, district, detail, true));
    }

    private String splitAddr(String full, int part) {
        if (full.isEmpty()) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "^(.{2,6}?省|.{2,6}?自治区|.{2,3}?市)?(.{2,6}?市|.{2,4}?自治州|.{2,3}?盟)?(.{2,6}?区|.{2,6}?县|.{2,4}?旗|.{2,3}?市)?(.*)$")
                .matcher(full);
        if (!m.find()) return part == 3 ? full : "";
        String g = m.group(part + 1);
        return g == null ? "" : g;
    }

    private void replace(AgentCheckoutSession session, AgentCheckoutRequest request) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        if (request.cartId() != null) {
            if (request.lineItems() != null) {
                throw invalid("cart_id 与 line_items 只能提供一项", "$.cart_id");
            }
            AgentCartView cart = carts.get(request.cartId());
            if (cart.buyer() != null) session.setBuyerEmail(cart.buyer().email());
            cart.lineItems().forEach(line -> quantities.put(
                    AgentProductId.decode(line.id(), "$.line_items"), line.quantity()));
        } else if (request.lineItems() != null) {
            for (var line : request.lineItems()) {
                if (line == null || line.quantity() == null || line.quantity().signum() <= 0) {
                    throw invalid("数量应为正整数", "$.line_items");
                }
                Long id = AgentProductId.tryDecode(line.id()).orElseThrow(() -> invalid("商品编号无效", "$.line_items"));
                try {
                    quantities.merge(id, line.quantity().intValueExact(), Math::addExact);
                } catch (ArithmeticException e) {
                    throw invalid("数量须为有效整数", "$.line_items");
                }
            }
        }
        if (quantities.isEmpty() || quantities.values().stream().anyMatch(n -> n <= 0)) {
            throw invalid("商品清单不能为空且数量须为正数", "$.line_items");
        }
        buyer(session, request);
        List<CheckoutLine> items = new ArrayList<>();
        quantities.forEach((id, count) -> items.add(new CheckoutLine(products.findById(id)
                .orElseThrow(() -> new AgentBusinessException(PRODUCT_NOT_FOUND, "商品不存在", "$.line_items")), count)));
        snapshot(session, items);
    }

    private void buyer(AgentCheckoutSession session, AgentCheckoutRequest request) {
        if (request.currency() != null && !"CNY".equals(request.currency())) {
            throw invalid("仅支持 CNY", "$.currency");
        }
        var buyer = request.buyer();
        if (buyer == null) return;
        if (buyer.id() != null) session.setBuyerRef(buyer.id());
        if (buyer.email() != null) session.setBuyerEmail(buyer.email());
        if ((session.getBuyerRef() != null && session.getBuyerRef().length() > 128)
                || (session.getBuyerEmail() != null && session.getBuyerEmail().length() > 128)) {
            throw invalid("买家标识或邮箱过长", "$.buyer");
        }
    }

    private void snapshot(AgentCheckoutSession session, List<CheckoutLine> items) {
        List<Line> lines = new ArrayList<>();
        long total = 0;
        for (CheckoutLine item : items) {
            Product p = item.product();
            long price = MoneyUtils.yuanToFen(p.getPrice());
            // orders.total_amount 为 decimal(12,2)，先判断上限，避免乘法溢出。
            if (price > (999_999_999_999L - total) / item.quantity()) {
                throw invalid("订单金额超限", "$.line_items");
            }
            long amount = price * item.quantity();
            lines.add(new Line(AgentProductId.encode(p.getId()), p.getName(), item.quantity(), price, amount));
            total += amount;
        }
        session.setLineItems(json.writeValueAsString(lines));
        session.setTotals(json.writeValueAsString(List.of(new Total("total", total))));
    }

    private AgentCheckoutSession find(String id, LockModeType lock) {
        var session = db.find(AgentCheckoutSession.class, id, lock);
        if (session == null) throw new AgentBusinessException(SESSION_NOT_FOUND, "结算会话不存在", "$.id");
        return session;
    }

    private AgentCheckoutSession active(String id, boolean completing) {
        var session = find(id, LockModeType.PESSIMISTIC_WRITE);
        if (!"in_progress".equals(session.getStatus())) {
            throw new ClosedSession(completing ? orderLink(session) : null);
        }
        session.setUpdatedAt(Instant.now());
        return session;
    }

    private List<Line> lines(AgentCheckoutSession session) {
        return List.of(json.readValue(session.getLineItems(), Line[].class));
    }

    private OrderLink orderLink(AgentCheckoutSession session) {
        if (session.getOrderId() == null) return null;
        String no = db.find(Order.class, session.getOrderId()).getOrderNo();
        return new OrderLink(no, session.getId(), base + "/orders/" + no);
    }

    private AgentCheckoutView view(AgentCheckoutSession session) {
        String url = base + "/checkout_sessions/" + session.getId();
        var result = new AgentCheckoutView(session.getId(), session.getStatus(), session.getCurrency(),
                lines(session), List.of(json.readValue(session.getTotals(), Total[].class)),
                List.of(), List.of(new Link("self", url)), orderLink(session));
        if (json.writeValueAsString(result).length() > 10000) {
            throw invalid("结算内容超过幂等缓存容量", "$.line_items");
        }
        return result;
    }

    private AgentBusinessException invalid(String message, String param) {
        return new AgentBusinessException(INVALID_PARAMS, message, param);
    }

    public static class ClosedSession extends RuntimeException {
        private final OrderLink order;

        ClosedSession(OrderLink order) {
            super(order == null ? "会话已结束" : "该会话已生成订单");
            this.order = order;
        }

        public OrderLink order() { return order; }
    }
}

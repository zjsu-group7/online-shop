package com.group7.shop.service;

import com.group7.shop.common.BusinessException;
import com.group7.shop.dto.CheckoutResult;
import com.group7.shop.dto.PurchaseOrderView;
import com.group7.shop.entity.CartItem;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.Order;
import com.group7.shop.entity.OrderItem;
import com.group7.shop.entity.OrderStatus;
import com.group7.shop.entity.Payment;
import com.group7.shop.entity.PaymentChannel;
import com.group7.shop.entity.PaymentStatus;
import com.group7.shop.entity.Product;
import com.group7.shop.entity.ProductCloseReason;
import com.group7.shop.entity.ProductStatus;
import com.group7.shop.repository.CartItemRepository;
import com.group7.shop.repository.OrderItemRepository;
import com.group7.shop.repository.OrderRepository;
import com.group7.shop.repository.PaymentRepository;
import com.group7.shop.repository.ProductRepository;
import com.group7.shop.repository.ShippingAddressRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

@Service
public class OrderService {
    private final OrderRepository orders;
    private final OrderItemRepository orderItems;
    private final CartItemRepository cart;
    private final ProductRepository products;
    private final PaymentRepository payments;
    private final ShippingAddressRepository addresses;

    public OrderService(OrderRepository orders, OrderItemRepository orderItems,
                        CartItemRepository cart, ProductRepository products, PaymentRepository payments,
                        ShippingAddressRepository addresses) {
        this.orders = orders;
        this.orderItems = orderItems;
        this.cart = cart;
        this.products = products;
        this.payments = payments;
        this.addresses = addresses;
    }

    @Transactional
    public CheckoutResult checkout(Customer customer, List<Long> selectedIds) {
        return checkout(customer, selectedIds, null);
    }

    @Transactional
    public CheckoutResult checkout(Customer customer, List<Long> selectedIds, Long addressId) {
        if (selectedIds == null || selectedIds.isEmpty() || selectedIds.stream().anyMatch(id -> id == null)) {
            throw BusinessException.badRequest("请选择购物车商品");
        }
        Long selectedAddressId = addressId == null
                ? addresses.findByCustomerIdAndDefaultFlagTrue(customer.getId()).map(a -> a.getId()).orElse(null)
                : addresses.findByIdAndCustomerId(addressId, customer.getId())
                    .orElseThrow(() -> BusinessException.notFound("收货地址不存在")).getId();
        List<Long> ids = new ArrayList<>(new LinkedHashSet<>(selectedIds));
        List<CartItem> selected = cart.findByCustomerIdAndIdIn(customer.getId(), ids);
        if (selected.size() != ids.size()) {
            throw BusinessException.badRequest("勾选中包含不存在或非本人的购物车条目");
        }
        List<CheckoutResult.RejectedCartItem> rejected = new ArrayList<>();
        List<CartItem> accepted = new ArrayList<>();
        List<CheckoutLine> locked = new ArrayList<>();
        for (Long id : ids) {
            CartItem item = selected.stream().filter(candidate -> candidate.getId().equals(id)).findFirst().orElseThrow();
            Product product = products.findByIdForUpdate(item.getProductId()).orElse(null);
            if (product == null || product.getStatus() != ProductStatus.ON_SALE ||
                    product.availableStock() < item.getQuantity()) {
                rejected.add(new CheckoutResult.RejectedCartItem(id, "商品已下架或库存不足"));
                continue;
            }
            product.lockStock(item.getQuantity());
            accepted.add(item);
            locked.add(new CheckoutLine(product, item.getQuantity()));
        }
        if (accepted.isEmpty()) {
            return new CheckoutResult(null, rejected);
        }
        Order order = checkout(customer, selectedAddressId, locked);
        cart.deleteAll(accepted);
        return new CheckoutResult(view(order), rejected);
    }

    record CheckoutLine(Product product, int quantity) {}

    /** Web 和 Agent 各自校验、锁库存，共用待支付订单和价格快照。 */
    Order checkout(Customer customer, Long selectedAddressId, List<CheckoutLine> locked) {
        BigDecimal total = BigDecimal.ZERO;
        for (CheckoutLine line : locked) {
            total = total.add(line.product().getPrice().multiply(BigDecimal.valueOf(line.quantity())));
        }
        Order order = orders.save(new Order(UUID.randomUUID().toString().replace("-", ""),
                customer.getId(), total, customer.getDefaultTradePlace()));
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setAddressId(selectedAddressId);
        for (CheckoutLine line : locked) {
            Product product = line.product();
            orderItems.save(new OrderItem(order.getId(), product.getId(), product.getName(),
                    product.getPrice(), line.quantity()));
        }
        return order;
    }

    @Transactional
    public PurchaseOrderView cancelByCustomer(Long customerId, Long orderId) {
        return cancelByCustomer(customerId, orderId, null);
    }

    @Transactional
    public PurchaseOrderView cancelByCustomer(Long customerId, Long orderId, String reason) {
        Order order = orders.findByIdForUpdate(orderId).orElseThrow(() -> BusinessException.notFound("订单不存在"));
        if (!order.getCustomerId().equals(customerId)) {
            throw BusinessException.notFound("订单不存在");
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw BusinessException.conflict("仅待支付订单可由买家取消");
        }
        return cancel(order, reason);
    }

    @Transactional
    public PurchaseOrderView cancelBySeller(Long orderId) {
        return cancelBySeller(orderId, null);
    }

    @Transactional
    public PurchaseOrderView cancelBySeller(Long orderId, String reason) {
        Order order = orders.findByIdForUpdate(orderId).orElseThrow(() -> BusinessException.notFound("订单不存在"));
        if (order.getStatus().isTerminal()) {
            throw BusinessException.conflict("订单已结束");
        }
        return cancel(order, reason);
    }

    private PurchaseOrderView cancel(Order order, String reason) {
        for (OrderItem item : orderItems.findByOrderIdOrderByIdAsc(order.getId())) {
            Product product = products.findByIdForUpdate(item.getProductId()).orElseThrow();
            if (Boolean.TRUE.equals(order.getAgentOrder())) {
                // Agent 订单在 complete 时已直扣 stock，取消一律回补 stock。
                product.restoreStock(item.getQuantity());
            } else if (order.getStatus().ordinal() >= OrderStatus.PAID.ordinal()) {
                product.restoreStock(item.getQuantity());
                if (product.getCloseReason() == ProductCloseReason.OUT_OF_STOCK) {
                    product.reopen();
                }
            } else {
                product.unlockStock(item.getQuantity());
            }
        }
        if (order.getStatus().ordinal() >= OrderStatus.PAID.ordinal()) {
            refund(order.getId());
        }
        order.setStatus(OrderStatus.CANCELLED);
        order.setUpdatedAt(Instant.now());
        if (reason != null && !reason.isBlank()) {
            order.setCancelReason(reason.trim());
        }
        return view(order);
    }

    @Transactional
    public PurchaseOrderView advanceBySeller(Long orderId, OrderStatus next) {
        Order order = orders.findByIdForUpdate(orderId).orElseThrow(() -> BusinessException.notFound("订单不存在"));
        OrderStatus current = order.getStatus();
        if (current.isTerminal() || next == null || next == OrderStatus.CANCELLED ||
                current.ordinal() < OrderStatus.PAID.ordinal() ||
                next.ordinal() != current.ordinal() + 1 || next == OrderStatus.COMPLETED) {
            throw BusinessException.conflict("订单状态不可回退或跳级");
        }
        order.setStatus(next);
        order.setUpdatedAt(Instant.now());
        return view(order);
    }

    @Transactional
    public Payment pay(Long customerId, String orderNo, PaymentChannel channel) {
        if (channel == null) {
            throw BusinessException.badRequest("请选择支付渠道");
        }
        Order candidate = orders.findByOrderNo(orderNo).orElseThrow(() -> BusinessException.notFound("订单不存在"));
        Order order = orders.findByIdForUpdate(candidate.getId()).orElseThrow();
        if (!order.getCustomerId().equals(customerId)) {
            throw BusinessException.notFound("订单不存在");
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw BusinessException.badRequest("订单不在待支付状态");
        }
        if (order.getCreatedAt().isBefore(Instant.now().minus(Duration.ofHours(24)))) {
            throw BusinessException.badRequest("订单已超时");
        }
        for (OrderItem item : orderItems.findByOrderIdOrderByIdAsc(order.getId())) {
            Product product = products.findByIdForUpdate(item.getProductId()).orElseThrow();
            // Agent 订单在 complete 时已直扣库存，支付时不再重复扣减。
            if (!Boolean.TRUE.equals(order.getAgentOrder())) {
                product.commitStock(item.getQuantity());
            }
            if (product.getStock() == 0 && product.getStatus() == ProductStatus.ON_SALE) {
                product.closeOutOfStock();
            }
        }
        Payment payment = payments.save(new Payment(order.getId(), channel, order.getTotalAmount()));
        order.setStatus(OrderStatus.PAID);
        order.setUpdatedAt(Instant.now());
        return payment;
    }

    @Transactional
    public Payment refund(Long orderId) {
        Payment payment = payments.findByOrderId(orderId)
                .orElseThrow(() -> BusinessException.notFound("支付记录不存在"));
        if (payment.getStatus() != PaymentStatus.SUCCESS) {
            throw BusinessException.conflict("订单已退款");
        }
        payment.markRefunded();
        return payment;
    }

    @Transactional
    public PurchaseOrderView confirmReceipt(Long customerId, String orderNo) {
        Order candidate = orders.findByOrderNo(orderNo).orElseThrow(() -> BusinessException.notFound("订单不存在"));
        Order order = orders.findByIdForUpdate(candidate.getId()).orElseThrow();
        if (!order.getCustomerId().equals(customerId)) {
            throw BusinessException.notFound("订单不存在");
        }
        if (order.getStatus() != OrderStatus.SHIPPED) {
            throw BusinessException.badRequest("订单尚未发货或已完成");
        }
        order.setStatus(OrderStatus.COMPLETED);
        order.setUpdatedAt(Instant.now());
        return view(order);
    }

    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void cancelExpiredPayments() {
        Instant cutoff = Instant.now().minus(Duration.ofHours(24));
        for (Order stale : orders.findByStatusAndCreatedAtBefore(OrderStatus.PENDING_PAYMENT, cutoff)) {
            Order order = orders.findByIdForUpdate(stale.getId()).orElseThrow();
            if (order.getStatus() == OrderStatus.PENDING_PAYMENT && order.getCreatedAt().isBefore(cutoff)) {
                cancel(order, "支付超时");
            }
        }
    }

    @Transactional(readOnly = true)
    public Page<PurchaseOrderView> listCustomerOrders(Long customerId, int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw BusinessException.badRequest("页码或每页数量不合法");
        }
        return orders.findByCustomerId(customerId, PageRequest.of(page - 1, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))).map(this::view);
    }

    private PurchaseOrderView view(Order order) {
        List<PurchaseOrderView.Item> items = orderItems.findByOrderIdOrderByIdAsc(order.getId()).stream()
                .map(item -> new PurchaseOrderView.Item(item.getProductId(), item.getProductName(),
                        item.getUnitPrice(), item.getQuantity())).toList();
        return new PurchaseOrderView(order.getId(), order.getOrderNo(), order.getStatus(),
                order.getTotalAmount(), order.getCreatedAt(), items);
    }
}

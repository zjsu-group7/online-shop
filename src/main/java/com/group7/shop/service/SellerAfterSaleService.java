package com.group7.shop.service;

import com.group7.shop.common.BusinessException;
import com.group7.shop.dto.AfterSaleResolveRequest;
import com.group7.shop.dto.AfterSaleView;
import com.group7.shop.dto.PageResult;
import com.group7.shop.entity.AfterSale;
import com.group7.shop.entity.AfterSaleStatus;
import com.group7.shop.entity.AfterSaleType;
import com.group7.shop.entity.OrderItem;
import com.group7.shop.entity.Payment;
import com.group7.shop.entity.PaymentStatus;
import com.group7.shop.entity.Product;
import com.group7.shop.entity.ProductCloseReason;
import com.group7.shop.entity.ProductStatus;
import com.group7.shop.order.OrderViewNormalizer;
import com.group7.shop.repository.AfterSaleRepository;
import com.group7.shop.repository.OrderItemRepository;
import com.group7.shop.repository.PaymentRepository;
import com.group7.shop.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;

/**
 * 卖家侧售后处理（挑战需求 C.3，李宇轩负责；契约见《接口设计》11.6）。
 *
 * <p>售后是**线下协商**：买家提交申请 → 商家线下沟通 → 商家在系统里标记结果，
 * 因此本域只有两个动作——「看列表」和「标记结果」，没有审核流、没有中间状态。
 *
 * <p>标记结果时的跨域调用按契约 11.6 分工：
 * <ul>
 *   <li>{@code REFUND}（仅退款）：调订单核心域（周琳皓）的退款能力，将支付记录置为已退款，
 *       即「原路退回」；同一订单已退款过的不重复退款（幂等）；</li>
 *   <li>{@code RETURN}（退货）：调商品域的 {@code restoreStock}，退回商品回补库存；</li>
 *   <li>{@code EXCHANGE}（换货）：退旧 +qty 回补、发新 −qty 扣减，净变化为 0，库存总数不变；
 *       若扣减后库存归零则在售商品自动下架，与「库存为 0 自动下架」的全局规则保持一致。</li>
 * </ul>
 *
 * <p>库存一律用悲观写锁（{@code findByIdForUpdate}）读取后再改，避免与支付扣减、订单取消回补并发时丢更新。
 * 售后不改变订单的 7 状态（SRS 3.9：无「售后中」状态）。
 */
@Service
public class SellerAfterSaleService {

    private static final Logger log = LoggerFactory.getLogger(SellerAfterSaleService.class);

    /** 售后结果的中文文案，用于日志与提示。 */
    private static final String RESULT_HINT = "REFUND（退款）/ RETURN（退货）/ EXCHANGE（换货）";

    private final AfterSaleRepository afterSales;
    private final OrderItemRepository orderItems;
    private final ProductRepository products;
    private final PaymentRepository payments;
    private final OrderService orderService;
    private final AfterSaleViewAssembler assembler;

    public SellerAfterSaleService(AfterSaleRepository afterSales, OrderItemRepository orderItems,
                                  ProductRepository products, PaymentRepository payments,
                                  OrderService orderService, AfterSaleViewAssembler assembler) {
        this.afterSales = afterSales;
        this.orderItems = orderItems;
        this.products = products;
        this.payments = payments;
        this.orderService = orderService;
        this.assembler = assembler;
    }

    /**
     * 售后申请列表，新建的在前。
     *
     * @param status 状态过滤，空表示全部；非法取值直接 400，避免「拼错状态 → 空列表 → 以为数据丢了」
     * @param page   页码，从 1 开始
     * @param size   每页条数，1～100
     */
    @Transactional(readOnly = true)
    public PageResult<AfterSaleView> list(String status, Integer page, Integer size) {
        int safePage = OrderViewNormalizer.requirePage(page);
        int safeSize = OrderViewNormalizer.requireSize(size);
        PageRequest pageable = PageRequest.of(safePage - 1, safeSize, Sort.by(Sort.Order.desc("id")));

        AfterSaleStatus filter = parseStatus(status);
        Page<AfterSale> result = filter == null
                ? afterSales.findAll(pageable)
                : afterSales.findByStatus(filter, pageable);
        return new PageResult<>(safePage, safeSize, result.getTotalElements(),
                assembler.toViews(result.getContent()));
    }

    /**
     * 标记处理结果：退款 / 退货 / 换货。
     *
     * <p>只有「待处理」的申请可以被标记；已处理或买家已撤销的申请返回 400，避免同一单被反复退款 / 回补库存。
     *
     * @param id      售后申请 id
     * @param request 处理结果
     * @return 处理后的售后申请视图（status = RESOLVED，result = 本次结果）
     * @throws BusinessException 404 申请不存在；400 参数非法 / 申请非待处理 / 订单未支付
     */
    @Transactional
    public AfterSaleView resolve(Long id, AfterSaleResolveRequest request) {
        if (id == null) {
            throw BusinessException.badRequest("售后申请编号必填");
        }
        AfterSale afterSale = afterSales.findById(id)
                .orElseThrow(() -> BusinessException.notFound("售后申请不存在"));
        if (afterSale.getStatus() != AfterSaleStatus.PENDING) {
            throw BusinessException.badRequest("该售后申请"
                    + (afterSale.getStatus() == AfterSaleStatus.CANCELLED ? "已被买家撤销" : "已处理")
                    + "，不能重复标记");
        }
        AfterSaleType result = parseResult(request == null ? null : request.result());
        int quantity = quantityOf(afterSale);

        switch (result) {
            case REFUND -> refund(afterSale);
            case RETURN -> restoreStock(afterSale.getProductId(), quantity);
            case EXCHANGE -> exchangeStock(afterSale.getProductId(), quantity);
        }

        afterSale.resolve(result);
        log.info("卖家处理售后 {}：订单 {} / 商品 {}，结果 {} ×{}",
                afterSale.getId(), afterSale.getOrderId(), afterSale.getProductId(), result, quantity);
        return assembler.toView(afterSale);
    }

    /* ==================== 三种结果的处理 ==================== */

    /** 退款：原路退回（支付记录置为已退款）；同一订单已退款过的不重复退款，保证幂等。 */
    private void refund(AfterSale afterSale) {
        Payment payment = payments.findByOrderId(afterSale.getOrderId()).orElse(null);
        if (payment == null) {
            throw BusinessException.badRequest("该订单没有支付记录，无法原路退回");
        }
        if (payment.getStatus() == PaymentStatus.REFUNDED) {
            log.info("订单 {} 的支付记录已退款，售后 {} 不重复退款", afterSale.getOrderId(), afterSale.getId());
            return;
        }
        orderService.refund(afterSale.getOrderId());
    }

    /** 退货：退回商品按件回补库存；因缺货自动下架的商品在回补后恢复在售。 */
    private void restoreStock(Long productId, int quantity) {
        Product product = products.findByIdForUpdate(productId)
                .orElseThrow(() -> BusinessException.notFound("商品不存在"));
        product.restoreStock(quantity);
        if (product.getCloseReason() == ProductCloseReason.OUT_OF_STOCK) {
            product.reopen();
        }
    }

    /**
     * 换货：退旧 +quantity、发新 −quantity，库存总数不变（同款换新）。
     *
     * <p>先回补再扣减，保证扣减时库存一定足够（回补前库存 ≥ 0），不会出现负库存；
     * 扣减不走 {@code commitStock}，因为它会同时释放「锁定库存」，而锁定库存属于其它待支付订单。
     */
    private void exchangeStock(Long productId, int quantity) {
        Product product = products.findByIdForUpdate(productId)
                .orElseThrow(() -> BusinessException.notFound("商品不存在"));
        product.restoreStock(quantity);
        product.changeStock(product.stockOrZero() - quantity);
        if (product.stockOrZero() == 0 && product.getStatus() == ProductStatus.ON_SALE) {
            product.closeOutOfStock();
        }
    }

    /* ==================== 入参解析 ==================== */

    /** 售后退回 / 换货的件数取订单明细数量；明细缺失（脏数据）时按 1 件处理，不因缺数据阻断处理。 */
    private int quantityOf(AfterSale afterSale) {
        OrderItem item = orderItems.findById(afterSale.getOrderItemId()).orElse(null);
        int quantity = item == null ? 1 : item.getQuantity();
        return Math.max(1, quantity);
    }

    /** 状态过滤：忽略大小写，非法取值 400 并列出可选值。 */
    private static AfterSaleStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase();
        for (AfterSaleStatus candidate : AfterSaleStatus.values()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        throw BusinessException.badRequest("售后状态取值不合法，可选："
                + String.join(" / ", Arrays.stream(AfterSaleStatus.values()).map(Enum::name).toList()));
    }

    /** 处理结果：忽略大小写，非法取值 400 并列出可选值。 */
    private static AfterSaleType parseResult(String result) {
        if (result == null || result.isBlank()) {
            throw BusinessException.badRequest("请选择处理结果，可选：" + RESULT_HINT);
        }
        String normalized = result.trim().toUpperCase();
        for (AfterSaleType candidate : AfterSaleType.values()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        throw BusinessException.badRequest("处理结果不合法，可选：" + RESULT_HINT);
    }
}

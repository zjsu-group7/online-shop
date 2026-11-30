package com.group7.shop.service;

import com.group7.shop.common.AccountGuard;
import com.group7.shop.common.BusinessException;
import com.group7.shop.dto.AfterSaleCreateRequest;
import com.group7.shop.dto.AfterSaleView;
import com.group7.shop.entity.AfterSale;
import com.group7.shop.entity.AfterSaleStatus;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.Order;
import com.group7.shop.entity.OrderItem;
import com.group7.shop.repository.AfterSaleRepository;
import com.group7.shop.repository.OrderItemRepository;
import com.group7.shop.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Base64;
import java.util.List;

/**
 * 买家侧售后申请（挑战需求 C.3，华天遥负责；契约见《接口设计》11.6）。
 *
 * <p>规则口径：
 * <ul>
 *   <li>按单品发起：{@code orderItemId} 必须属于当前客户本人的订单，否则 404（防越权枚举）；</li>
 *   <li>无时间窗口、无订单状态限制（契约 11.6），但同一申请在商家处理前可撤销；</li>
 *   <li>图片 ≤5 张、JPG/PNG、单张 ≤5MB——校验在本层做，因为「≤5MB」需要解码 data URI 才能判断；</li>
 *   <li>视图装配复用 {@link AfterSaleViewAssembler}，与卖家侧（李宇轩）返回同一形状。</li>
 * </ul>
 */
@Service
public class BuyerAfterSaleService {

    /** 单张图片上限：5MB（对 data URI 的 base64 内容解码后判断）。 */
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final int MAX_IMAGES = 5;

    private final AfterSaleRepository afterSales;
    private final OrderItemRepository orderItems;
    private final OrderRepository orders;
    private final AfterSaleViewAssembler assembler;

    public BuyerAfterSaleService(AfterSaleRepository afterSales, OrderItemRepository orderItems,
                                 OrderRepository orders, AfterSaleViewAssembler assembler) {
        this.afterSales = afterSales;
        this.orderItems = orderItems;
        this.orders = orders;
        this.assembler = assembler;
    }

    /** 发起售后申请（按单品）。 */
    @Transactional
    public AfterSaleView create(Customer customer, AfterSaleCreateRequest request) {
        OrderItem item = orderItems.findById(request.orderItemId())
                .orElseThrow(() -> BusinessException.notFound("订单商品不存在"));

        // orderItemId 本身就是外部传入的数字，必须核对它所在订单是否属于当前客户
        Order order = orders.findById(item.getOrderId())
                .orElseThrow(() -> BusinessException.notFound("订单不存在"));
        AccountGuard.requirePrivateOwner("订单", order.getCustomerId(), customer);

        List<String> images = normalizeImages(request.images());

        AfterSale afterSale = new AfterSale(order.getId(), customer.getId(), item.getId(),
                item.getProductId(), item.getProductName(), request.type(),
                request.title().trim(), request.description().trim(),
                images.isEmpty() ? null : String.join(",", images));
        return assembler.toView(afterSales.save(afterSale));
    }

    /** 我的售后申请列表，新建的在前。 */
    @Transactional(readOnly = true)
    public List<AfterSaleView> list(Long customerId) {
        return assembler.toViews(afterSales.findByCustomerIdOrderByIdDesc(customerId));
    }

    /** 售后详情（仅本人）。 */
    @Transactional(readOnly = true)
    public AfterSaleView detail(Customer customer, Long id) {
        AfterSale afterSale = afterSales.findById(id).orElse(null);
        return assembler.toView(AccountGuard.requireOwnedAfterSale(afterSale, customer));
    }

    /** 撤销申请：仅「待处理」可撤销；已处理或已撤销 → 400。 */
    @Transactional
    public AfterSaleView cancel(Customer customer, Long id) {
        AfterSale afterSale = afterSales.findById(id).orElse(null);
        afterSale = AccountGuard.requireOwnedAfterSale(afterSale, customer);

        if (afterSale.getStatus() == AfterSaleStatus.RESOLVED) {
            throw BusinessException.badRequest("商家已处理该售后申请，无法撤销");
        }
        if (afterSale.getStatus() == AfterSaleStatus.CANCELLED) {
            throw BusinessException.badRequest("该售后申请已撤销，请勿重复撤销");
        }
        afterSale.cancel();
        return assembler.toView(afterSales.save(afterSale));
    }

    /* ---------- 内部 ---------- */

    /**
     * 图片校验与归一化：≤5 张；每张为 JPG/PNG——
     * data URI 解码后判断类型与大小（≤5MB），普通地址按扩展名判断。
     */
    private List<String> normalizeImages(List<String> images) {
        if (images == null || images.isEmpty()) {
            return List.of();
        }
        if (images.size() > MAX_IMAGES) {
            throw BusinessException.badRequest("图片最多上传 " + MAX_IMAGES + " 张");
        }
        for (String image : images) {
            if (image == null || image.isBlank()) {
                throw BusinessException.badRequest("图片地址不能为空");
            }
            validateImage(image.trim());
        }
        return images.stream().map(String::trim).toList();
    }

    private void validateImage(String image) {
        if (image.startsWith("data:image/")) {
            validateDataUri(image);
            return;
        }
        String lower = image.toLowerCase();
        if (!lower.endsWith(".jpg") && !lower.endsWith(".jpeg") && !lower.endsWith(".png")) {
            throw BusinessException.badRequest("图片仅支持 JPG/PNG 格式");
        }
    }

    /** data URI 校验：MIME 必须是 png/jpeg，解码后不超过 5MB。 */
    private void validateDataUri(String image) {
        int comma = image.indexOf(',');
        if (comma < 0) {
            throw BusinessException.badRequest("图片 data URI 格式不正确");
        }
        String header = image.substring(0, comma).toLowerCase();
        if (!header.startsWith("data:image/png") && !header.startsWith("data:image/jpeg")) {
            throw BusinessException.badRequest("图片仅支持 JPG/PNG 格式");
        }
        String base64 = image.substring(comma + 1);
        long bytes;
        try {
            bytes = Base64.getDecoder().decode(base64).length;
        } catch (IllegalArgumentException ex) {
            throw BusinessException.badRequest("图片 data URI 不是合法的 Base64 内容");
        }
        if (bytes > MAX_IMAGE_BYTES) {
            throw BusinessException.badRequest("单张图片不能超过 5MB");
        }
    }
}

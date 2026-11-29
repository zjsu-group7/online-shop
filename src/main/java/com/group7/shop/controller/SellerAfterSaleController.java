package com.group7.shop.controller;

import com.group7.shop.common.Result;
import com.group7.shop.dto.AfterSaleResolveRequest;
import com.group7.shop.dto.AfterSaleView;
import com.group7.shop.dto.PageResult;
import com.group7.shop.service.SellerAfterSaleService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 卖家后台售后处理（挑战需求 C.3，李宇轩负责）。
 *
 * <pre>
 * GET  /api/seller/after-sales               售后申请列表（status 过滤 + 分页，新建在前）
 * POST /api/seller/after-sales/{id}/resolve   标记处理结果（退款 / 退货 / 换货）
 * </pre>
 *
 * <p>两条接口都在 {@code SellerAuthInterceptor} 覆盖范围内（/api/seller/**），本类不解析 token。
 * 买家侧的发起 / 查看 / 撤销由华天遥的售后域提供（/api/customer/after-sales），两边共用
 * {@link AfterSaleView} 形状，前端只写一套渲染。
 */
@RestController
@RequestMapping("/api/seller/after-sales")
public class SellerAfterSaleController {

    private final SellerAfterSaleService sellerAfterSaleService;

    public SellerAfterSaleController(SellerAfterSaleService sellerAfterSaleService) {
        this.sellerAfterSaleService = sellerAfterSaleService;
    }

    /** 售后列表：status 选填（PENDING/RESOLVED/CANCELLED），page 从 1 开始，size 1～100。 */
    @GetMapping
    public Result<PageResult<AfterSaleView>> list(@RequestParam(required = false) String status,
                                                  @RequestParam(required = false) Integer page,
                                                  @RequestParam(required = false) Integer size) {
        return Result.success(sellerAfterSaleService.list(status, page, size));
    }

    /**
     * 标记处理结果：REFUND（退款，原路退回）/ RETURN（退货，回补库存）/ EXCHANGE（换货，退旧发新）。
     * 只有「待处理」的申请可标记，重复标记返回 400。
     */
    @PostMapping("/{id}/resolve")
    public Result<AfterSaleView> resolve(@PathVariable Long id,
                                         @Valid @RequestBody AfterSaleResolveRequest request) {
        return Result.success("售后已处理", sellerAfterSaleService.resolve(id, request));
    }
}

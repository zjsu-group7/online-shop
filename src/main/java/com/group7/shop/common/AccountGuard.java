package com.group7.shop.common;

import com.group7.shop.entity.AfterSale;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.ShippingAddress;
import org.springframework.http.HttpStatus;

/**
 * 账号隔离守卫（李宇轩负责，挑战需求 B/C 的账号权限要求）。
 *
 * <p>收藏、购物车、订单、收货地址、售后申请都是「属于某个客户」的数据。全组的统一口径是：
 * <ol>
 *   <li><b>身份只从 token 取</b>：{@code customerId} 一律来自
 *       {@code CustomerAuthInterceptor} 写入的 request attribute，任何接口都不接受
 *       请求体/URL 里的 customerId；</li>
 *   <li><b>归属必须二次核对</b>：即使 service 已按 customerId 过滤，
 *       对单条资源的读写操作（取消订单、删除购物车项、取消收藏、查询地址、撤销售后）
 *       仍要核对记录的归属，用到本条守卫。</li>
 * </ol>
 *
 * <p>越权分两档（《接口设计》10.5 / 11.8）：
 * <ul>
 *   <li><b>按 id 直接寻址的买家私有资源</b>（收货地址、售后申请、物流、订单）：
 *       「记录不存在」与「不是本人的记录」一律返回 <b>404</b>，避免 id 被枚举出他人数据
 *       ——{@link #requirePrivateOwner} 与两个实体重载；</li>
 *   <li><b>记录已确定属于他人</b>（上游误把他人记录传进来、后续引入多商家）：
 *       返回 <b>403</b> 兜底，避免越权被静默忽略——{@link #requireOwner}。</li>
 * </ul>
 */
public final class AccountGuard {

    private AccountGuard() {
    }

    /**
     * 校验当前登录客户是否为资源的归属人，否则抛 403。
     *
     * @param resource        资源名称，用于错误提示（如「订单」「购物车条目」「收藏」）
     * @param ownerCustomerId 资源记录的归属客户 id，记录缺失时传 {@code null}
     * @param current         当前登录客户（由拦截器注入，非空）
     */
    public static void requireOwner(String resource, Long ownerCustomerId, Customer current) {
        if (current == null || current.getId() == null) {
            throw BusinessException.unauthorized("未登录或登录已失效");
        }
        if (ownerCustomerId == null || !ownerCustomerId.equals(current.getId())) {
            throw forbidden(resource);
        }
    }

    /** 便捷重载：直接用两个 id 比较。 */
    public static void requireOwner(String resource, Long ownerCustomerId, Long currentCustomerId) {
        if (currentCustomerId == null) {
            throw BusinessException.unauthorized("未登录或登录已失效");
        }
        if (ownerCustomerId == null || !ownerCustomerId.equals(currentCustomerId)) {
            throw forbidden(resource);
        }
    }

    /**
     * 买家私有资源（收货地址、售后申请）的存在性 + 归属校验（挑战需求 C 扩展）。
     *
     * <p>按 id 直接寻址的接口统一走这里：记录不存在、或记录属于他人，都返回同一个 404 文案，
     * 让调用方无法通过状态码区分「不存在」与「别人的」。
     *
     * @param resource        资源名称，如「收货地址」「售后申请」
     * @param ownerCustomerId 资源记录的归属客户 id，记录缺失时传 {@code null}
     * @param current         当前登录客户（由拦截器注入，非空）
     * @return 归属校验通过时返回其归属客户 id
     */
    public static Long requirePrivateOwner(String resource, Long ownerCustomerId, Customer current) {
        if (current == null || current.getId() == null) {
            throw BusinessException.unauthorized("未登录或登录已失效");
        }
        if (ownerCustomerId == null || !ownerCustomerId.equals(current.getId())) {
            throw BusinessException.notFound(resource + "不存在");
        }
        return ownerCustomerId;
    }

    /**
     * 收货地址归属校验：地址不存在或不属于当前客户 → 404。
     *
     * <p>供地址域的查询 / 修改 / 删除 / 设默认复用，避免每个接口各写一遍 if。
     *
     * @param address 已按 id 查出的地址，查不到时传 {@code null}
     * @param current 当前登录客户
     * @return 校验通过的地址（非空），便于链式使用
     */
    public static ShippingAddress requireOwnedAddress(ShippingAddress address, Customer current) {
        if (address == null) {
            throw BusinessException.notFound("收货地址不存在");
        }
        requirePrivateOwner("收货地址", address.getCustomerId(), current);
        return address;
    }

    /**
     * 售后申请归属校验：申请不存在或不属于当前客户 → 404。
     *
     * <p>买家查看 / 撤销售后时使用；卖家侧不适用（系统只有唯一卖家账号，不做「归属卖家」过滤）。
     *
     * @param afterSale 已按 id 查出的售后申请，查不到时传 {@code null}
     * @param current   当前登录客户
     * @return 校验通过的售后申请（非空），便于链式使用
     */
    public static AfterSale requireOwnedAfterSale(AfterSale afterSale, Customer current) {
        if (afterSale == null) {
            throw BusinessException.notFound("售后申请不存在");
        }
        requirePrivateOwner("售后申请", afterSale.getCustomerId(), current);
        return afterSale;
    }

    /** 越权提示不携带资源细节，避免被用来探测他人数据。 */
    private static BusinessException forbidden(String resource) {
        return new BusinessException(HttpStatus.FORBIDDEN, "无权操作他人的" + resource);
    }
}

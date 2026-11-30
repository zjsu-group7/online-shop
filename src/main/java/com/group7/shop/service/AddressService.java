package com.group7.shop.service;

import com.group7.shop.common.AccountGuard;
import com.group7.shop.dto.AddressSaveRequest;
import com.group7.shop.dto.AddressView;
import com.group7.shop.entity.Customer;
import com.group7.shop.entity.ShippingAddress;
import com.group7.shop.repository.ShippingAddressRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 收货地址（挑战需求 C.2，华天遥负责；契约见《接口设计》11.4）。
 *
 * <p>规则口径：
 * <ul>
 *   <li>地址数量无上限；默认地址全店唯一——设新默认时旧默认自动失效，由本服务在同一事务内保证；</li>
 *   <li>客户的<b>第一个地址自动成为默认</b>：契约规定下单「缺省用默认地址」，若首地址不是默认，
 *       买家不下拉选择就永远没有默认可用；</li>
 *   <li>归属校验统一走 {@link AccountGuard#requireOwnedAddress}——地址不存在或不属于当前客户
 *       返回同一个 404，不让调用方区分「不存在」与「别人的」（防 id 枚举）。</li>
 * </ul>
 */
@Service
public class AddressService {

    private final ShippingAddressRepository addresses;

    public AddressService(ShippingAddressRepository addresses) {
        this.addresses = addresses;
    }

    /** 地址列表：默认地址在前，其余按创建时间倒序（仓储方法保证顺序）。 */
    @Transactional(readOnly = true)
    public List<AddressView> list(Long customerId) {
        return addresses.findByCustomerIdOrderByDefaultFlagDescIdDesc(customerId).stream()
                .map(AddressView::from)
                .toList();
    }

    /** 新增地址；客户的首个地址自动成为默认。 */
    @Transactional
    public AddressView create(Customer customer, AddressSaveRequest request) {
        boolean wantDefault = Boolean.TRUE.equals(request.isDefault());
        List<ShippingAddress> existing = addresses.findByCustomerIdOrderByDefaultFlagDescIdDesc(customer.getId());
        boolean firstAddress = existing.isEmpty();

        ShippingAddress address = new ShippingAddress(customer.getId(),
                request.recipientName().trim(), request.phone().trim(),
                request.province().trim(), request.city().trim(), request.district().trim(),
                request.detail().trim(), firstAddress || wantDefault);
        ShippingAddress saved = addresses.save(address);

        if (!firstAddress && wantDefault) {
            clearOtherDefaults(customer.getId(), saved.getId());
        }
        return AddressView.from(saved);
    }

    /**
     * 修改地址（全量替换）；{@code isDefault} 缺省时保持原值，避免前端回传遗漏把默认地址悄悄抹掉。
     */
    @Transactional
    public AddressView update(Customer customer, Long id, AddressSaveRequest request) {
        ShippingAddress address = ownedAddress(customer, id);

        address.setRecipientName(request.recipientName().trim());
        address.setPhone(request.phone().trim());
        address.setProvince(request.province().trim());
        address.setCity(request.city().trim());
        address.setDistrict(request.district().trim());
        address.setDetail(request.detail().trim());

        Boolean wantDefault = request.isDefault();
        if (Boolean.TRUE.equals(wantDefault)) {
            clearOtherDefaults(customer.getId(), address.getId());
            address.setDefaultFlag(true);
        } else if (wantDefault != null) {
            address.setDefaultFlag(false);
        }
        return AddressView.from(addresses.save(address));
    }

    /** 删除地址（仅本人）。 */
    @Transactional
    public void delete(Customer customer, Long id) {
        addresses.delete(ownedAddress(customer, id));
    }

    /** 设为默认地址：旧默认自动失效（同一事务内先清后设）。 */
    @Transactional
    public AddressView setDefault(Customer customer, Long id) {
        ShippingAddress address = ownedAddress(customer, id);
        clearOtherDefaults(customer.getId(), address.getId());
        address.setDefaultFlag(true);
        return AddressView.from(addresses.save(address));
    }

    /* ---------- 内部 ---------- */

    /** 归属校验：地址不存在或不属于当前客户 → 404「收货地址不存在」。 */
    private ShippingAddress ownedAddress(Customer customer, Long id) {
        ShippingAddress address = addresses.findById(id).orElse(null);
        return AccountGuard.requireOwnedAddress(address, customer);
    }

    /** 清除该客户其它地址的默认标记（排除 excludeId），保证默认地址唯一。 */
    private void clearOtherDefaults(Long customerId, Long excludeId) {
        addresses.findByCustomerIdOrderByDefaultFlagDescIdDesc(customerId).stream()
                .filter(item -> !item.getId().equals(excludeId) && Boolean.TRUE.equals(item.getDefaultFlag()))
                .forEach(item -> {
                    item.setDefaultFlag(false);
                    addresses.save(item);
                });
    }
}

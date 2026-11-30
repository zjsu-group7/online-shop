package com.group7.shop.repository;

import com.group7.shop.entity.ShippingAddress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** 收货地址数据访问接口（负责人：华天遥；表结构牵头：李婉婷）。 */
public interface ShippingAddressRepository extends JpaRepository<ShippingAddress, Long> {

    /** 买家地址列表：默认地址在前，其余按创建时间倒序。 */
    List<ShippingAddress> findByCustomerIdOrderByDefaultFlagDescIdDesc(Long customerId);

    /** 归属校验：地址存在且属于该客户。 */
    Optional<ShippingAddress> findByIdAndCustomerId(Long id, Long customerId);

    /** 客户的默认地址。 */
    Optional<ShippingAddress> findByCustomerIdAndDefaultFlagTrue(Long customerId);

    void deleteByIdAndCustomerId(Long id, Long customerId);
}

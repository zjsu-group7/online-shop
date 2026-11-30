package com.group7.shop.repository;

import com.group7.shop.entity.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** 物流记录数据访问接口（负责人：李宇轩 / 华天遥；表结构牵头：李婉婷）。 */
public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    Optional<Shipment> findByOrderId(Long orderId);
}

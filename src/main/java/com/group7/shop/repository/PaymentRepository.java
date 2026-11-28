package com.group7.shop.repository;

import com.group7.shop.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** 支付记录数据访问接口（负责人：周琳皓；表结构牵头：李婉婷）。 */
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByOrderId(Long orderId);
}

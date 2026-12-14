package com.group7.shop.repository;

import com.group7.shop.entity.AgentIdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 幂等记录数据访问（李婉婷负责，Agent+ 升级）。
 */
public interface AgentIdempotencyRepository extends JpaRepository<AgentIdempotencyRecord, String> {
}

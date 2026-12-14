package com.group7.shop.repository;

import com.group7.shop.entity.AgentCart;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 智能体购物车数据访问（李婉婷负责，Agent+ 升级）。
 */
public interface AgentCartRepository extends JpaRepository<AgentCart, String> {
}

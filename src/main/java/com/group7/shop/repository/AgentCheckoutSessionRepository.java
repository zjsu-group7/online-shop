package com.group7.shop.repository;

import com.group7.shop.entity.AgentCheckoutSession;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 智能体结算会话数据访问（李婉婷负责，Agent+ 升级）。
 */
public interface AgentCheckoutSessionRepository extends JpaRepository<AgentCheckoutSession, String> {
}

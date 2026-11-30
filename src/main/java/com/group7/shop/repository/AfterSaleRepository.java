package com.group7.shop.repository;

import com.group7.shop.entity.AfterSale;
import com.group7.shop.entity.AfterSaleStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** 售后申请数据访问接口（负责人：华天遥 / 李宇轩；表结构牵头：李婉婷）。 */
public interface AfterSaleRepository extends JpaRepository<AfterSale, Long> {

    /** 买家售后列表（按创建时间倒序）。 */
    List<AfterSale> findByCustomerIdOrderByIdDesc(Long customerId);

    /** 卖家按状态过滤的售后列表。 */
    List<AfterSale> findByStatusOrderByIdDesc(AfterSaleStatus status);

    /** 卖家售后列表（分页 + 状态过滤，接口契约 11.6 要求 page/size）。 */
    Page<AfterSale> findByStatus(AfterSaleStatus status, Pageable pageable);
}

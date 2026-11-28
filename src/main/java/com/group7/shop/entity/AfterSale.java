package com.group7.shop.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * 售后申请（挑战需求 C，负责人：华天遥 / 李宇轩；表结构牵头：李婉婷）。
 * 按单品发起（关联 orderItemId）；售后为线下协商，商家标记结果。
 */
@Entity
@Table(name = "after_sales",
        indexes = {
                @Index(name = "idx_after_sale_order", columnList = "order_id"),
                @Index(name = "idx_after_sale_customer", columnList = "customer_id")
        })
public class AfterSale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    /** 申请客户 id（冗余，便于买家按账号隔离查询）。 */
    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "order_item_id", nullable = false)
    private Long orderItemId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    /** 商品名称快照。 */
    @Column(name = "product_name", nullable = false, length = 100)
    private String productName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AfterSaleType type;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 2000)
    private String description;

    /** 图片 URL 列表，逗号分隔（≤5 张）。 */
    @Column(length = 2000)
    private String images;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AfterSaleStatus status = AfterSaleStatus.PENDING;

    /** 处理结果；仅 RESOLVED 时有值。 */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private AfterSaleType result;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected AfterSale() {
    }

    public AfterSale(Long orderId, Long customerId, Long orderItemId, Long productId,
                     String productName, AfterSaleType type, String title,
                     String description, String images) {
        this.orderId = orderId;
        this.customerId = customerId;
        this.orderItemId = orderItemId;
        this.productId = productId;
        this.productName = productName;
        this.type = type;
        this.title = title;
        this.description = description;
        this.images = images;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (status == null) {
            status = AfterSaleStatus.PENDING;
        }
    }

    /** 商家标记处理结果。 */
    public void resolve(AfterSaleType result) {
        this.result = result;
        this.status = AfterSaleStatus.RESOLVED;
        this.updatedAt = Instant.now();
    }

    /** 买家撤销（商家未处理前）。 */
    public void cancel() {
        this.status = AfterSaleStatus.CANCELLED;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getOrderId() { return orderId; }
    public Long getCustomerId() { return customerId; }
    public Long getOrderItemId() { return orderItemId; }
    public Long getProductId() { return productId; }
    public String getProductName() { return productName; }
    public AfterSaleType getType() { return type; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public String getImages() { return images; }
    public AfterSaleStatus getStatus() { return status; }
    public AfterSaleType getResult() { return result; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}

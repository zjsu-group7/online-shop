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
 * 物流记录（挑战需求 C，负责人：李宇轩 / 华天遥；表结构牵头：李婉婷）。
 * 发货时生成；物流状态 mock 推进（待揽收 → 运输中 → 派送中 → 已签收）。
 */
@Entity
@Table(name = "shipments",
        indexes = @Index(name = "uk_shipment_order", columnList = "order_id", unique = true))
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属订单 id，一个订单一条物流记录。 */
    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Carrier carrier;

    @Column(name = "tracking_no", nullable = false, length = 64)
    private String trackingNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LogisticsStatus status = LogisticsStatus.PICKUP;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected Shipment() {
    }

    public Shipment(Long orderId, Carrier carrier, String trackingNo) {
        this.orderId = orderId;
        this.carrier = carrier;
        this.trackingNo = trackingNo;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (status == null) {
            status = LogisticsStatus.PICKUP;
        }
    }

    public Long getId() { return id; }
    public Long getOrderId() { return orderId; }
    public Carrier getCarrier() { return carrier; }
    public String getTrackingNo() { return trackingNo; }
    public LogisticsStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setStatus(LogisticsStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }
}

package com.group7.shop.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * 收货地址（挑战需求 C，负责人：华天遥；表结构牵头：李婉婷）。
 * 买家账号绑定、可多个；默认地址唯一（设新默认旧默认自动失效，由服务层保证）。
 */
@Entity
@Table(name = "shipping_addresses",
        indexes = @Index(name = "idx_address_customer", columnList = "customer_id"))
public class ShippingAddress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "recipient_name", nullable = false, length = 50)
    private String recipientName;

    @Column(nullable = false, length = 20)
    private String phone;

    @Column(nullable = false, length = 50)
    private String province;

    @Column(nullable = false, length = 50)
    private String city;

    @Column(nullable = false, length = 50)
    private String district;

    @Column(nullable = false, length = 200)
    private String detail;

    /** 是否默认地址；唯一（对外 DTO 字段名为 isDefault）。 */
    @Column(name = "is_default", nullable = false)
    private Boolean defaultFlag = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShippingAddress() {
    }

    public ShippingAddress(Long customerId, String recipientName, String phone,
                           String province, String city, String district, String detail,
                           Boolean defaultFlag) {
        this.customerId = customerId;
        this.recipientName = recipientName;
        this.phone = phone;
        this.province = province;
        this.city = city;
        this.district = district;
        this.detail = detail;
        this.defaultFlag = defaultFlag == null ? false : defaultFlag;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (defaultFlag == null) {
            defaultFlag = false;
        }
    }

    public Long getId() { return id; }
    public Long getCustomerId() { return customerId; }
    public String getRecipientName() { return recipientName; }
    public String getPhone() { return phone; }
    public String getProvince() { return province; }
    public String getCity() { return city; }
    public String getDistrict() { return district; }
    public String getDetail() { return detail; }
    public Boolean getDefaultFlag() { return defaultFlag; }
    public Instant getCreatedAt() { return createdAt; }

    public void setRecipientName(String recipientName) { this.recipientName = recipientName; }
    public void setPhone(String phone) { this.phone = phone; }
    public void setProvince(String province) { this.province = province; }
    public void setCity(String city) { this.city = city; }
    public void setDistrict(String district) { this.district = district; }
    public void setDetail(String detail) { this.detail = detail; }
    public void setDefaultFlag(Boolean defaultFlag) { this.defaultFlag = defaultFlag; }
}

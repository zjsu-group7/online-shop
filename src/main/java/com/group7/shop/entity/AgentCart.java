package com.group7.shop.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * 智能体购物车（李婉婷负责，Agent+ 升级）。
 * 独立于 Web 的账号绑定 cart_items；line_items / totals 存 JSON 字符串（全量替换语义），24h 过期。
 */
@Entity
@Table(name = "agent_carts")
public class AgentCart {

    @Id
    @Column(name = "id", nullable = false, length = 64)
    private String id;

    @Column(name = "line_items", length = 10000)
    private String lineItems;

    @Column(name = "buyer_email", length = 128)
    private String buyerEmail;

    @Column(name = "currency", length = 3)
    private String currency;

    @Column(name = "totals", length = 2000)
    private String totals;

    @Column(name = "continue_url", length = 500)
    private String continueUrl;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AgentCart() {
    }

    public AgentCart(String id, String lineItems, String buyerEmail, String currency,
                     String totals, String continueUrl, Instant expiresAt, String status) {
        this.id = id;
        this.lineItems = lineItems;
        this.buyerEmail = buyerEmail;
        this.currency = currency;
        this.totals = totals;
        this.continueUrl = continueUrl;
        this.expiresAt = expiresAt;
        this.status = status;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public String getId() {
        return id;
    }

    public String getLineItems() {
        return lineItems;
    }

    public void setLineItems(String lineItems) {
        this.lineItems = lineItems;
    }

    public String getBuyerEmail() {
        return buyerEmail;
    }

    public void setBuyerEmail(String buyerEmail) {
        this.buyerEmail = buyerEmail;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getTotals() {
        return totals;
    }

    public void setTotals(String totals) {
        this.totals = totals;
    }

    public String getContinueUrl() {
        return continueUrl;
    }

    public void setContinueUrl(String continueUrl) {
        this.continueUrl = continueUrl;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

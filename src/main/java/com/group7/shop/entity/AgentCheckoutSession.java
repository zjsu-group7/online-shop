package com.group7.shop.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * 智能体结算会话（李婉婷负责，Agent+ 升级）。
 * 状态机 in_progress → completed / canceled；line_items / totals / messages 存 JSON 字符串。
 */
@Entity
@Table(name = "agent_checkout_sessions")
public class AgentCheckoutSession {

    @Id
    @Column(name = "id", nullable = false, length = 64)
    private String id;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "currency", length = 3)
    private String currency;

    @Column(name = "line_items", length = 10000)
    private String lineItems;

    @Column(name = "totals", length = 2000)
    private String totals;

    @Column(name = "messages", length = 2000)
    private String messages;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "buyer_email", length = 128)
    private String buyerEmail;

    @Column(name = "buyer_ref", length = 128)
    private String buyerRef;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected AgentCheckoutSession() {
    }

    public AgentCheckoutSession(String id, String status, String currency,
                                String lineItems, String totals, String messages) {
        this.id = id;
        this.status = status;
        this.currency = currency;
        this.lineItems = lineItems;
        this.totals = totals;
        this.messages = messages;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getLineItems() {
        return lineItems;
    }

    public void setLineItems(String lineItems) {
        this.lineItems = lineItems;
    }

    public String getTotals() {
        return totals;
    }

    public void setTotals(String totals) {
        this.totals = totals;
    }

    public String getMessages() {
        return messages;
    }

    public void setMessages(String messages) {
        this.messages = messages;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getBuyerEmail() {
        return buyerEmail;
    }

    public void setBuyerEmail(String buyerEmail) {
        this.buyerEmail = buyerEmail;
    }

    public String getBuyerRef() {
        return buyerRef;
    }

    public void setBuyerRef(String buyerRef) {
        this.buyerRef = buyerRef;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

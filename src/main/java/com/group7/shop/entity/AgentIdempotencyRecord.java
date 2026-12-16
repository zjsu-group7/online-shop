package com.group7.shop.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * 幂等记录（李婉婷负责，Agent+ 升级）。
 * 按 Idempotency-Key 全局去重，缓存 agent POST 的响应，24h 过期；重复请求回放缓存。
 */
@Entity
@Table(name = "agent_idempotency")
public class AgentIdempotencyRecord {

    @Id
    @Column(name = "idempotency_key", nullable = false, length = 255)
    private String idempotencyKey;

    @Column(name = "method", nullable = false, length = 10)
    private String method;

    @Column(name = "path", nullable = false, length = 255)
    private String path;

    @Column(name = "status", nullable = false)
    private Integer status;

    @Column(name = "response_body", length = 10000)
    private String responseBody;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected AgentIdempotencyRecord() {
    }

    public AgentIdempotencyRecord(String idempotencyKey, String method, String path,
                                  Integer status, String responseBody,
                                  Instant createdAt, Instant expiresAt) {
        this.idempotencyKey = idempotencyKey;
        this.method = method;
        this.path = path;
        this.status = status;
        this.responseBody = responseBody;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getMethod() {
        return method;
    }

    public String getPath() {
        return path;
    }

    public Integer getStatus() {
        return status;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}

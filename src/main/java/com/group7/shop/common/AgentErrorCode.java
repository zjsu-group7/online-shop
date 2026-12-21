package com.group7.shop.common;

import org.springframework.http.HttpStatus;

/**
 * Agent 接口错误码（对齐 ACP 协议 §7 错误对象；李婉婷负责，Agent+ 升级）。
 */
public enum AgentErrorCode {

    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "invalid_request", "UNAUTHORIZED"),
    INVALID_PARAMS(HttpStatus.BAD_REQUEST, "invalid_request", "INVALID_PARAMS"),
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "invalid_request", "PRODUCT_NOT_FOUND"),
    STOCK_NOT_ENOUGH(HttpStatus.CONFLICT, "invalid_request", "STOCK_NOT_ENOUGH"),
    SESSION_NOT_FOUND(HttpStatus.NOT_FOUND, "invalid_request", "SESSION_NOT_FOUND"),
    SESSION_NOT_CANCELABLE(HttpStatus.METHOD_NOT_ALLOWED, "invalid_request", "SESSION_NOT_CANCELABLE"),
    CART_NOT_FOUND(HttpStatus.NOT_FOUND, "invalid_request", "CART_NOT_FOUND"),
    ORDER_ALREADY_EXISTS(HttpStatus.CONFLICT, "request_not_idempotent", "ORDER_ALREADY_EXISTS"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "processing_error", "INTERNAL_ERROR");

    private final HttpStatus httpStatus;
    private final String type;
    private final String code;

    AgentErrorCode(HttpStatus httpStatus, String type, String code) {
        this.httpStatus = httpStatus;
        this.type = type;
        this.code = code;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }

    public String getType() {
        return type;
    }

    public String getCode() {
        return code;
    }
}

package com.group7.shop.common;

/**
 * Agent 接口业务异常：携带协议错误码与定位路径（李婉婷负责，Agent+ 升级）。
 * 由 {@link GlobalExceptionHandler#handleAgentBusinessException} 统一转成协议错误对象。
 */
public class AgentBusinessException extends RuntimeException {

    private final AgentErrorCode errorCode;
    private final String param;

    public AgentBusinessException(AgentErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public AgentBusinessException(AgentErrorCode errorCode, String message, String param) {
        super(message);
        this.errorCode = errorCode;
        this.param = param;
    }

    public AgentErrorCode getErrorCode() {
        return errorCode;
    }

    public String getParam() {
        return param;
    }
}

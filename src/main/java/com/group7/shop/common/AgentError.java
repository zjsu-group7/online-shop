package com.group7.shop.common;

/**
 * 协议错误对象：{ "type", "code", "message", "param" }（对齐 ACP，区别于 Web 的 {code,message,data}）。
 */
public record AgentError(String type, String code, String message, String param) {

    public static AgentError of(AgentErrorCode errorCode, String message, String param) {
        return new AgentError(errorCode.getType(), errorCode.getCode(), message, param);
    }

    /**
     * 手动序列化为 JSON 字符串，供拦截器 / 过滤器在无法注入 ObjectMapper 时直接写入响应。
     * type / code 为枚举固定值；message / param 做最小转义（反斜杠与双引号）。
     */
    public String toJson() {
        return "{\"type\":\"" + type + "\",\"code\":\"" + code + "\",\"message\":\""
                + escape(message) + "\",\"param\":"
                + (param == null ? "null" : "\"" + escape(param) + "\"") + "}";
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

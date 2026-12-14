package com.group7.shop.config;

import com.group7.shop.common.AgentError;
import com.group7.shop.common.AgentErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * agent 接口 Bearer 鉴权（迭代 6 阶段 1，负责人：李宇轩）。
 * 校验 Authorization: Bearer <key>；与 Web 的 X-Token 完全隔离。
 */
@Component
public class AgentAuthInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AgentAuthInterceptor.class);
    private static final String BEARER = "Bearer ";

    private final byte[] expectedKey;

    public AgentAuthInterceptor(@Value("${agent.api-key:}") String apiKey) {
        this.expectedKey = apiKey == null ? new byte[0] : apiKey.getBytes(StandardCharsets.UTF_8);
        if (this.expectedKey.length == 0) {
            log.warn("agent.api-key 未配置，所有 agent 接口将返回 401");
        }
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (expectedKey.length == 0) {
            reject(response, "服务端未配置 agent.api-key");
            return false;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            reject(response, "缺少 Authorization: Bearer 请求头");
            return false;
        }
        byte[] presented = header.substring(BEARER.length()).trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(presented, expectedKey)) {
            reject(response, "Bearer 凭证无效");
            return false;
        }
        return true;
    }

    private void reject(HttpServletResponse response, String message) throws IOException {
        response.setStatus(AgentErrorCode.UNAUTHORIZED.getHttpStatus().value());
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(AgentError.of(
                AgentErrorCode.UNAUTHORIZED,
                message,
                "$.headers.Authorization").toJson());
    }
}

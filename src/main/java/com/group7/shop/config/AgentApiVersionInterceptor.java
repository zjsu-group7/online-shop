package com.group7.shop.config;

import com.group7.shop.common.AgentError;
import com.group7.shop.common.AgentErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * API-Version 校验（李婉婷负责，Agent+ 升级）。
 * 所有 agent 接口须携带 API-Version: 2026-11-19；缺失或版本不支持返回 400 INVALID_PARAMS。
 * 与 Bearer 鉴权（李宇轩的 AgentAuthInterceptor）相互独立、各管一摊。
 */
@Component
public class AgentApiVersionInterceptor implements HandlerInterceptor {

    public static final String SUPPORTED_VERSION = "2026-11-19";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        String version = request.getHeader("API-Version");
        if (version == null || !SUPPORTED_VERSION.equals(version.trim())) {
            response.setStatus(AgentErrorCode.INVALID_PARAMS.getHttpStatus().value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write(AgentError.of(AgentErrorCode.INVALID_PARAMS,
                    "不支持的 API-Version，须为 " + SUPPORTED_VERSION, "$.headers.API-Version").toJson());
            return false;
        }
        return true;
    }
}

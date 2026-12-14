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
 * <p>校验 {@code Authorization: Bearer <agent.api-key>}。这里用的是**静态共享密钥**，不是 JWT：
 * 全校只有一个 key、由平台登记时填入，没有用户身份、没有签发与过期，因此不做验签也不查库。
 * 与 Web 的 {@code X-Token}（{@code SellerAuthInterceptor} / {@code CustomerAuthInterceptor}）
 * 完全隔离：两套凭证互不通用，拿 Web token 打 agent 接口必然 401。</p>
 *
 * <p>注册见 {@link AgentAuthWebConfig}；版本校验由 {@link AgentApiVersionInterceptor} 负责，两者各管一摊，
 * 同一次请求先过版本、再过鉴权（注册顺序由两个 WebConfig 决定，任一顺序都不影响契约：版本错报 400、鉴权错报 401）。</p>
 *
 * @author 李宇轩
 */
@Component
public class AgentAuthInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AgentAuthInterceptor.class);

    private static final String BEARER = "Bearer ";

    /** 预置 key（application.yml: agent.api-key）；未配置时保持空数组，等价于拒绝一切请求（fail-closed）。 */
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
        // CORS 预检不带 Authorization，放行交给后续处理；真实请求仍要走下面的校验。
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
            // 不回显收到的内容，避免日志里留明文凭证。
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
        response.getWriter().write(AgentError.of(AgentErrorCode.UNAUTHORIZED, message, "$.headers.Authorization").toJson());
    }
}

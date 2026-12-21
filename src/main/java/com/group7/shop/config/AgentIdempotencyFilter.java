package com.group7.shop.config;

import com.group7.shop.common.AgentError;
import com.group7.shop.common.AgentErrorCode;
import com.group7.shop.entity.AgentIdempotencyRecord;
import com.group7.shop.repository.AgentIdempotencyRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * 幂等横切（李婉婷负责，Agent+ 升级）。
 * 所有 agent POST 必带 Idempotency-Key（UUID v4，≤255 字符）；重复请求回放缓存响应 + 头 Idempotent-Replayed: true。
 * 例外：商家智能体 chat（{@code POST /api/agent/chat}）为只读咨询接口，平台智能体调用不带幂等键，缺省时放行；带键仍按幂等处理。
 * 用 Filter（而非拦截器）是为了能包裹响应、缓存响应体后原样回放；仅作用于 agent POST 路径。
 */
@Component
public class AgentIdempotencyFilter extends OncePerRequestFilter {

    private static final Duration TTL = Duration.ofHours(24);

    private final AgentIdempotencyRepository idempotencyRepository;

    public AgentIdempotencyFilter(AgentIdempotencyRepository idempotencyRepository) {
        this.idempotencyRepository = idempotencyRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!isAgentPost(request)) {
            chain.doFilter(request, response);
            return;
        }

        String key = request.getHeader("Idempotency-Key");
        if (key == null || key.isBlank()) {
            // 商家智能体 chat 为只读咨询接口：平台智能体调用不带 Idempotency-Key，缺省时直接放行；
            // 调用方若带了键，仍走下面的幂等缓存/回放逻辑。
            if (isChatPost(request)) {
                chain.doFilter(request, response);
                return;
            }
            writeError(response, AgentErrorCode.INVALID_PARAMS,
                    "缺少 Idempotency-Key 请求头", "$.headers.Idempotency-Key");
            return;
        }
        if (key.length() > 255) {
            writeError(response, AgentErrorCode.INVALID_PARAMS,
                    "Idempotency-Key 超过 255 字符", "$.headers.Idempotency-Key");
            return;
        }

        Optional<AgentIdempotencyRecord> cached = idempotencyRepository.findById(key);
        if (cached.isPresent() && cached.get().getExpiresAt().isAfter(Instant.now())) {
            replay(response, cached.get());
            return;
        }

        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        chain.doFilter(request, wrapper);

        int status = wrapper.getStatus();
        byte[] content = wrapper.getContentAsByteArray();
        if (status >= 200 && status < 300 && idempotencyRepository.findById(key).isEmpty()) {
            idempotencyRepository.save(new AgentIdempotencyRecord(
                    key,
                    request.getMethod(),
                    request.getRequestURI(),
                    status,
                    new String(content, StandardCharsets.UTF_8),
                    Instant.now(),
                    Instant.now().plus(TTL)
            ));
        }
        wrapper.copyBodyToResponse();
    }

    private boolean isAgentPost(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String uri = request.getRequestURI();
        return uri.startsWith("/carts") || uri.startsWith("/checkout_sessions") || uri.startsWith("/api/agent");
    }

    /** 商家智能体 chat 的 POST（平台调用不带幂等键，单独放行）。 */
    private boolean isChatPost(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/agent/chat");
    }

    private void replay(HttpServletResponse response, AgentIdempotencyRecord record) throws IOException {
        response.setStatus(record.getStatus());
        response.setHeader("Idempotent-Replayed", "true");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(record.getResponseBody());
    }

    private void writeError(HttpServletResponse response, AgentErrorCode code, String message, String param)
            throws IOException {
        response.setStatus(code.getHttpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(AgentError.of(code, message, param).toJson());
    }
}

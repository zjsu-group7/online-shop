package com.group7.shop.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 缓存命中会跳过 MVC 拦截器，结算须在幂等回放之前校验凭证及版本。 */
@Component
@Order(0)
public class AgentCheckoutFilter extends OncePerRequestFilter {
    private final AgentAuthInterceptor auth;
    private final AgentApiVersionInterceptor version;

    public AgentCheckoutFilter(AgentAuthInterceptor auth, AgentApiVersionInterceptor version) {
        this.auth = auth;
        this.version = version;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = org.springframework.web.util.UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        if ((path.equals("/checkout_sessions") || path.startsWith("/checkout_sessions/"))
                && (!auth.preHandle(request, response, this) || !version.preHandle(request, response, this))) {
            return;
        }
        chain.doFilter(request, response);
    }
}

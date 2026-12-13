package com.group7.shop.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册 agent 接口拦截器（李婉婷负责，Agent+ 升级）。
 * 覆盖路径：/carts/**、/checkout_sessions/**、/api/agent/**。
 * 目前登记 API-Version 校验；Bearer 鉴权（李宇轩的 AgentAuthInterceptor）后续在此追加。
 * 发现文档 /.well-known/acp.json 无需鉴权与版本，故不在此拦截。
 */
@Configuration
public class AgentWebConfig implements WebMvcConfigurer {

    private final AgentApiVersionInterceptor apiVersionInterceptor;

    public AgentWebConfig(AgentApiVersionInterceptor apiVersionInterceptor) {
        this.apiVersionInterceptor = apiVersionInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiVersionInterceptor)
                .addPathPatterns(
                        "/carts/**",
                        "/checkout_sessions/**",
                        "/api/agent/**"
                );
    }
}

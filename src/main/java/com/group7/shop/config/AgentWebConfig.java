package com.group7.shop.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册 agent API-Version 校验（李婉婷负责，Agent+ 升级）。
 * 覆盖路径：/carts/**、/checkout_sessions/**、/api/agent/**。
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
                .addPathPatterns("/carts/**", "/checkout_sessions/**", "/api/agent/**");
    }
}

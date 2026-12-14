package com.group7.shop.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册 agent Bearer 鉴权拦截器（李宇轩负责，阶段 1）。
 * 只覆盖 /api/agent/**；Cart / checkout 的注册由各自负责人补充。
 */
@Configuration
public class AgentAuthWebConfig implements WebMvcConfigurer {

    private final AgentAuthInterceptor agentAuthInterceptor;

    public AgentAuthWebConfig(AgentAuthInterceptor agentAuthInterceptor) {
        this.agentAuthInterceptor = agentAuthInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(agentAuthInterceptor)
                .addPathPatterns("/api/agent/**")
                .excludePathPatterns("/.well-known/**");
    }
}

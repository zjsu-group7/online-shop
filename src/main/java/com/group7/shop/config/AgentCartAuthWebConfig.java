package com.group7.shop.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 把李宇轩的 Bearer 鉴权器补注册到 Cart 根路径。
 *
 * <p>不改动李宇轩的 AgentAuthWebConfig：那个配置按职责只覆盖 /api/agent/**，
 * 而 Cart 的协议路径是根路径 /carts/**，因此这里单独注册，避免越界修改队友文件。</p>
 */
@Configuration
public class AgentCartAuthWebConfig implements WebMvcConfigurer {

    private final AgentAuthInterceptor agentAuthInterceptor;

    public AgentCartAuthWebConfig(AgentAuthInterceptor agentAuthInterceptor) {
        this.agentAuthInterceptor = agentAuthInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(agentAuthInterceptor)
                .addPathPatterns("/carts", "/carts/**");
    }
}

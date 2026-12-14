package com.group7.shop.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册 agent Bearer 鉴权拦截器（迭代 6 阶段 1，负责人：李宇轩）。
 * <p>本类只覆盖本人负责的 {@code /api/agent/**}（feed、chat）。发现文档 {@code /.well-known/**} 必须匿名可访问，故排除。</p>
 *
 * <p><b>关于 Cart 与 checkout：</b>契约里 {@code /carts/**}、{@code /checkout_sessions/**} 是根路径，
 * 不在 {@code /api/agent/**} 下，因此不归本类管辖。它们的鉴权由各自负责人自行注册
 * （{@link AgentAuthInterceptor} 已声明为 {@code @Component}，可直接注入复用，无需重写鉴权逻辑），
 * 或在 {@link AgentWebConfig#addInterceptors} 中由李婉婷追加一行注册——此处刻意不改他人文件。</p>
 *
 * @author 李宇轩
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

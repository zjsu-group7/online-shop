package com.group7.shop.controller;

import com.group7.shop.config.AgentApiVersionInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 发现文档 {@code GET /.well-known/acp.json}（迭代 6 阶段 1，负责人：李宇轩）。
 * <p>平台侧拿它判断本组商城「能干什么、去哪儿调」，必须**匿名可访问**，不带 Bearer、不带 API-Version。
 * 内容对齐课程《接入协议》§1：name / protocol / transports / capabilities / endpoints。</p>
 *
 * <p>这里用 Controller 而不是 static 下的静态 JSON：endpoints 要带公网地址，
 * 由 {@code agent.public-base-url} 现拼，省掉「部署时手改 JSON」这一步（Cloudflare Tunnel 地址每次重建都变）。</p>
 *
 * @author 李宇轩
 */
@RestController
public class AgentDiscoveryController {

    private final String publicBaseUrl;

    public AgentDiscoveryController(
            @Value("${agent.public-base-url:http://localhost:8080}") String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl == null || publicBaseUrl.isBlank()
                ? "http://localhost:8080"
                : publicBaseUrl.replaceAll("/+$", "");
    }

    @GetMapping("/.well-known/acp.json")
    public Map<String, Object> discovery() {
        Map<String, Object> protocol = new LinkedHashMap<>();
        protocol.put("name", "acp");
        protocol.put("version", AgentApiVersionInterceptor.SUPPORTED_VERSION);

        Map<String, Object> transport = new LinkedHashMap<>();
        transport.put("type", "http");
        transport.put("base_url", publicBaseUrl);

        // 只声明已经存在的入口，避免发现文档与实际能力不一致（chat 阶段 4 已上线，一并声明）。
        Map<String, Object> endpoints = new LinkedHashMap<>();
        endpoints.put("feed", publicBaseUrl + "/api/agent/feed");
        endpoints.put("carts", publicBaseUrl + "/carts");
        endpoints.put("checkout_sessions", publicBaseUrl + "/checkout_sessions");
        endpoints.put("chat", publicBaseUrl + "/api/agent/chat");

        Map<String, Object> authentication = new LinkedHashMap<>();
        authentication.put("type", "bearer");
        authentication.put("header", "Authorization");

        Map<String, Object> document = new LinkedHashMap<>();
        document.put("name", "浙江工商大学第 7 组 · 在线商城");
        document.put("protocol", protocol);
        document.put("transports", List.of(transport));
        document.put("capabilities", List.of("feed", "cart", "checkout_session", "chat"));
        document.put("authentication", authentication);
        document.put("endpoints", endpoints);
        return document;
    }
}

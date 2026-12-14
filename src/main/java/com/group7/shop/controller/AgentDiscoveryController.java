package com.group7.shop.controller;

import com.group7.shop.config.AgentApiVersionInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 发现文档 GET /.well-known/acp.json（迭代 6 阶段 1，负责人：李宇轩）。
 * 匿名可访问，endpoints 由 agent.public-base-url 现拼。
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

        Map<String, Object> endpoints = new LinkedHashMap<>();
        endpoints.put("feed", publicBaseUrl + "/api/agent/feed");
        endpoints.put("carts", publicBaseUrl + "/carts");
        endpoints.put("checkout_sessions", publicBaseUrl + "/checkout_sessions");

        Map<String, Object> authentication = new LinkedHashMap<>();
        authentication.put("type", "bearer");
        authentication.put("header", "Authorization");

        Map<String, Object> document = new LinkedHashMap<>();
        document.put("name", "浙江工商大学第 7 组 · 在线商城");
        document.put("protocol", protocol);
        document.put("transports", List.of(transport));
        document.put("capabilities", List.of("feed", "cart", "checkout_session"));
        document.put("authentication", authentication);
        document.put("endpoints", endpoints);
        return document;
    }
}

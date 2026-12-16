package com.group7.shop.controller;

import com.group7.shop.dto.AgentChatRequest;
import com.group7.shop.dto.AgentChatResponse;
import com.group7.shop.service.AgentChatService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商家智能体 chat 接口（迭代 6 阶段 4，邱圣洁）。
 * 契约：POST /api/agent/chat，入参 {session_id, question, context}，出参 {answer, products}。
 * 横切（已由李婉婷地基覆盖 /api/agent/**）：API-Version 校验、幂等；
 * Bearer 鉴权属李宇轩的 AgentAuthInterceptor，待其追加到 AgentWebConfig 后自动生效。
 */
@RestController
@RequestMapping("/api/agent")
public class AgentChatController {

    private final AgentChatService agentChatService;

    public AgentChatController(AgentChatService agentChatService) {
        this.agentChatService = agentChatService;
    }

    @PostMapping("/chat")
    public AgentChatResponse chat(@RequestBody AgentChatRequest request) {
        return agentChatService.chat(request);
    }
}

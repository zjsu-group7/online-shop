package com.group7.shop.controller;

import com.group7.shop.dto.AgentFeedResponse;
import com.group7.shop.service.AgentFeedService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商品 feed（迭代 6 阶段 1，负责人：李宇轩）。
 * GET /api/agent/feed?page=1&size=50，响应直接返回协议结构。
 */
@RestController
@RequestMapping("/api/agent")
public class AgentFeedController {

    private final AgentFeedService agentFeedService;

    public AgentFeedController(AgentFeedService agentFeedService) {
        this.agentFeedService = agentFeedService;
    }

    @GetMapping("/feed")
    public AgentFeedResponse feed(@RequestParam(required = false) String page,
                                  @RequestParam(required = false) String size) {
        return agentFeedService.feed(page, size);
    }
}

package com.group7.shop.controller;

import com.group7.shop.dto.AgentCartCreateRequest;
import com.group7.shop.dto.AgentCartUpdateRequest;
import com.group7.shop.dto.AgentCartView;
import com.group7.shop.service.AgentCartService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 智能体购物车 Cart（迭代 6 阶段 2，负责人：华天遥）。
 *
 * <pre>
 * POST   /carts              创建购物车
 * GET    /carts/{id}         检索购物车
 * PUT    /carts/{id}         全量替换 line_items
 * POST   /carts/{id}/cancel  取消购物车
 * </pre>
 *
 * Bearer 鉴权由 AgentCartAuthWebConfig 注册，API-Version 由 AgentWebConfig 注册，
 * POST 幂等由 AgentIdempotencyFilter 处理；响应直接返回协议原生 JSON。
 */
@RestController
@RequestMapping("/carts")
public class AgentCartController {

    private final AgentCartService cartService;

    public AgentCartController(AgentCartService cartService) {
        this.cartService = cartService;
    }

    @PostMapping
    public ResponseEntity<AgentCartView> create(@RequestBody AgentCartCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(cartService.create(request));
    }

    @GetMapping("/{id}")
    public AgentCartView get(@PathVariable String id) {
        return cartService.get(id);
    }

    @PutMapping("/{id}")
    public AgentCartView replace(@PathVariable String id,
                                 @RequestBody AgentCartUpdateRequest request) {
        return cartService.replace(id, request);
    }

    @PostMapping("/{id}/cancel")
    public AgentCartView cancel(@PathVariable String id) {
        return cartService.cancel(id);
    }
}

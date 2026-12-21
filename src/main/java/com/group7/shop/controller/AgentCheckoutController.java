package com.group7.shop.controller;

import com.group7.shop.common.AgentError;
import com.group7.shop.common.AgentErrorCode;
import com.group7.shop.dto.AgentCheckoutRequest;
import com.group7.shop.dto.AgentCheckoutView;
import com.group7.shop.service.AgentCheckoutService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/checkout_sessions")
public class AgentCheckoutController {
    private final AgentCheckoutService checkout;

    public AgentCheckoutController(AgentCheckoutService checkout) {
        this.checkout = checkout;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AgentCheckoutView create(@RequestBody AgentCheckoutRequest request) {
        return checkout.create(request);
    }

    @GetMapping("/{id}")
    public AgentCheckoutView get(@PathVariable String id) {
        return checkout.get(id);
    }

    @PostMapping("/{id}")
    public AgentCheckoutView update(@PathVariable String id, @RequestBody AgentCheckoutRequest request) {
        return checkout.update(id, request);
    }

    @PostMapping("/{id}/complete")
    public AgentCheckoutView complete(@PathVariable String id,
            @RequestBody(required = false) AgentCheckoutRequest request) {
        return checkout.complete(id, request);
    }

    @PostMapping("/{id}/cancel")
    public AgentCheckoutView cancel(@PathVariable String id) {
        return checkout.cancel(id);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public AgentError invalidBody() {
        return AgentError.of(AgentErrorCode.INVALID_PARAMS, "请求体格式错误", "$");
    }

    @ExceptionHandler(AgentCheckoutService.ClosedSession.class)
    public ResponseEntity<?> closed(AgentCheckoutService.ClosedSession ex) {
        if (ex.order() != null) {
            var code = AgentErrorCode.ORDER_ALREADY_EXISTS;
            return ResponseEntity.status(409).body(new Conflict(code.getType(), code.getCode(),
                    ex.getMessage(), "$.id", ex.order()));
        }
        return ResponseEntity.status(405).body(AgentError.of(AgentErrorCode.SESSION_NOT_CANCELABLE, ex.getMessage(), "$.id"));
    }

    record Conflict(String type, String code, String message, String param, AgentCheckoutView.OrderLink order) {}
}

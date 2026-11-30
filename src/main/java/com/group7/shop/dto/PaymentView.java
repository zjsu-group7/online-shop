package com.group7.shop.dto;

import com.group7.shop.entity.PaymentChannel;
import com.group7.shop.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record PaymentView(Long paymentId, String orderNo, PaymentChannel channel,
                          BigDecimal amount, PaymentStatus status, Instant paidAt) {}

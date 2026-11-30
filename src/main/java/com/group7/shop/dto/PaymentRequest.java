package com.group7.shop.dto;

import com.group7.shop.entity.PaymentChannel;
import jakarta.validation.constraints.NotNull;

public record PaymentRequest(@NotNull PaymentChannel channel) {}

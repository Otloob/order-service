package com.outloob.order_service.dto.merchant;

import jakarta.validation.constraints.NotNull;

public record RejectOrderRequest(@NotNull RejectReason reason) {
}

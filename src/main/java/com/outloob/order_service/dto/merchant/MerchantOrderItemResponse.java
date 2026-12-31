package com.outloob.order_service.dto.merchant;

import com.outloob.order_service.entity.OrderItem;

import java.util.UUID;

/** Money is in piasters. */
public record MerchantOrderItemResponse(
        UUID itemId,
        String name,
        int quantity,
        long unitPrice,
        long lineTotal,
        String options,
        String notes
) {

    public static MerchantOrderItemResponse from(OrderItem item) {
        return new MerchantOrderItemResponse(
                item.getItemId(),
                item.getNameSnapshot(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.getLineTotal(),
                item.getOptions(),
                item.getNotes());
    }
}

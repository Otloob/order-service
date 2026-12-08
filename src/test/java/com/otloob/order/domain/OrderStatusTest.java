package com.otloob.order.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class OrderStatusTest {

    // الطريق الطبيعي: كل خطوة مسموحة
    @ParameterizedTest
    @CsvSource({
            "PENDING_PAYMENT, PLACED",
            "PLACED,          ACCEPTED",
            "ACCEPTED,        PREPARING",
            "PREPARING,       READY",
            "READY,           PICKED_UP",
            "PICKED_UP,       DELIVERED"
    })
    void happyPathIsAllowed(OrderStatus from, OrderStatus to) {
        assertTrue(from.canMoveTo(to));
    }

    // حاجات لازم تترفض
    @ParameterizedTest
    @CsvSource({
            "PENDING_PAYMENT, ACCEPTED",   // المطعم يقبل قبل الدفع
            "DELIVERED,       PREPARING",  // يرجع لورا
            "ACCEPTED,        CANCELLED",  // العميل يلغي بعد ما المطعم قبل
            "PLACED,          DELIVERED",  // يقفز خطوات
            "CANCELLED,       PLACED"      // يرجع من حالة نهائية
    })
    void invalidTransitionsAreRejected(OrderStatus from, OrderStatus to) {
        assertFalse(from.canMoveTo(to));
    }

    @Test
    void finalStatesGoNowhere() {
        assertTrue(OrderStatus.DELIVERED.isFinal());
        assertTrue(OrderStatus.CANCELLED.isFinal());
        assertTrue(OrderStatus.REJECTED.isFinal());
        assertTrue(OrderStatus.PAYMENT_FAILED.isFinal());
        assertFalse(OrderStatus.PLACED.isFinal());
    }
}
package com.otloob.order.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "order_status_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private Order order;

    @Enumerated(EnumType.STRING)
    private OrderStatus fromStatus;     // null في أول سطر

    @Enumerated(EnumType.STRING)
    private OrderStatus toStatus;

    @Enumerated(EnumType.STRING)
    private ChangedBy changedBy;

    private LocalDateTime changedAt;
    OrderStatusHistory(Order order, OrderStatus fromStatus,
                       OrderStatus toStatus, ChangedBy changedBy) {
        this.order = order;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.changedBy = changedBy;
        this.changedAt = LocalDateTime.now();
    }
}
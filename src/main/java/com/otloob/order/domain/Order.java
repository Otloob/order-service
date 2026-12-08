package com.otloob.order.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private Long restaurantId;
    private Long driverId;
    private Long cartId;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    // الفلوس بالقروش
    private long subtotal;
    private long deliveryFee;
    private long discount;
    private long total;

    private String paymentId;
    private String deliveryAddress;
    private String notes;

    @Version
    private Long version;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("changedAt ASC")
    private List<OrderStatusHistory> history = new ArrayList<>();

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }


    public static Order create(Long userId, Long restaurantId, Long cartId,
                               long subtotal, long deliveryFee, long discount, long total,
                               String deliveryAddress, String notes) {
        Order order = new Order();
        order.userId = userId;
        order.restaurantId = restaurantId;
        order.cartId = cartId;
        order.subtotal = subtotal;
        order.deliveryFee = deliveryFee;
        order.discount = discount;
        order.total = total;
        order.deliveryAddress = deliveryAddress;
        order.notes = notes;

        order.status = OrderStatus.PENDING_PAYMENT;
        order.history.add(new OrderStatusHistory(order, null, OrderStatus.PENDING_PAYMENT, ChangedBy.CUSTOMER));
        return order;
    }

    public void addItem(Long menuItemId, String name, long unitPrice, int quantity, String options) {
        items.add(new OrderItem(this, menuItemId, name, unitPrice, quantity, options));
    }

    public void changeStatus(OrderStatus next, ChangedBy changedBy) {
        if (!status.canMoveTo(next)) {
            throw new InvalidStatusTransitionException(status, next);
        }
        history.add(new OrderStatusHistory(this, status, next, changedBy));
        status = next;
    }
}
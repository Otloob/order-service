package com.outloob.order_service.entity;

import com.outloob.order_service.common.BaseEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "orders", uniqueConstraints = @UniqueConstraint(
        name = "uk_orders_customer_idempotency_key", columnNames = {"customer_id", "idempotency_key"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Order extends BaseEntity {

    @Id
    private UUID id;

    @Column(name = "short_code", nullable = false, length = 8)
    private String shortCode;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    /** Sent by the app; a repeated request has the same key. Null for orders older than V6. */
    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "restaurant_id", nullable = false)
    private UUID restaurantId;

    @Column(name = "cart_id")
    private UUID cartId;

    /** The cart version that was ordered; consume sends it back. Null for orders older than V3. */
    @Column(name = "cart_version")
    private Long cartVersion;

    @Column(name = "driver_id")
    private UUID driverId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private OrderStatus status = OrderStatus.PENDING_PAYMENT;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 16)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 32)
    private PaymentStatus paymentStatus;

    @Column(name = "payment_id", length = 64)
    private String paymentId;

    @Column(name = "food_subtotal", nullable = false)
    private long foodSubtotal;

    @Column(name = "delivery_fee", nullable = false)
    private long deliveryFee;

    @Column(name = "service_fee", nullable = false)
    private long serviceFee;

    @Column(name = "small_order_fee", nullable = false)
    private long smallOrderFee;

    @Column(name = "tax", nullable = false)
    private long tax;

    @Column(name = "promo_discount", nullable = false)
    private long promoDiscount;

    @Column(name = "tip", nullable = false)
    private long tip;

    @Column(name = "total", nullable = false)
    private long total;

    @Column(name = "currency", nullable = false, length = 3)
    @Builder.Default
    private String currency = "EGP";

    @Column(name = "delivery_address", length = 1000)
    private String deliveryAddress;

    @Column(name = "notes", length = 1000)
    private String notes;

    @Column(name = "placed_at")
    private Instant placedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 100)
    @Builder.Default
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("at ASC, id ASC")
    @Builder.Default
    private List<OrderStatusHistory> history = new ArrayList<>();

    @Version
    private long version;
}

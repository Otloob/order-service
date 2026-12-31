package com.outloob.order_service.repository;

import com.outloob.order_service.entity.ActorType;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.PaymentMethod;
import com.outloob.order_service.mapper.OrderMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
class OrderRepositoryTest {

    private static final Instant NOON = Instant.parse("2026-12-28T12:00:00Z");
    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20, Sort.by("placedAt", "id"));

    private final OrderMapper orderMapper = new OrderMapper();
    private final UUID restaurantId = UUID.randomUUID();

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void returnsOnlyTheRequestedStatusesOfThisRestaurantOldestFirst() {
        Order newer = savePlaced(restaurantId, NOON.plusSeconds(60));
        Order older = savePlaced(restaurantId, NOON);
        savePlaced(UUID.randomUUID(), NOON);
        Order rejected = savePlaced(restaurantId, NOON);
        orderMapper.transitionTo(rejected, OrderStatus.REJECTED);
        orderRepository.saveAndFlush(rejected);

        assertThat(find(Set.of(OrderStatus.PLACED), FIRST_PAGE).getContent())
                .extracting(Order::getId)
                .containsExactly(older.getId(), newer.getId());
    }

    @Test
    void hidesOrdersCancelledBeforePayment() {
        Order unpaid = orderMapper.createOrder(UUID.randomUUID(), restaurantId, PaymentMethod.CARD);
        orderMapper.transitionTo(unpaid, OrderStatus.CANCELLED);
        orderRepository.saveAndFlush(unpaid);
        Order paid = savePlaced(restaurantId, NOON);
        orderMapper.transitionTo(paid, OrderStatus.CANCELLED);
        orderRepository.saveAndFlush(paid);

        assertThat(find(Set.of(OrderStatus.CANCELLED), FIRST_PAGE).getContent())
                .extracting(Order::getId)
                .containsExactly(paid.getId());
    }

    @Test
    void splitsResultsIntoPages() {
        for (int i = 0; i < 5; i++) {
            savePlaced(restaurantId, NOON.plusSeconds(i));
        }

        Page<Order> last = find(Set.of(OrderStatus.PLACED), PageRequest.of(2, 2, FIRST_PAGE.getSort()));

        assertThat(last.getContent()).hasSize(1);
        assertThat(last.getTotalElements()).isEqualTo(5);
        assertThat(last.getTotalPages()).isEqualTo(3);
    }

    @Test
    void loadsTheItemsOfAPageWithOneQuery() {
        for (int i = 0; i < 10; i++) {
            savePlaced(restaurantId, NOON.plusSeconds(i));
        }
        entityManager.clear();
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        find(Set.of(OrderStatus.PLACED), FIRST_PAGE)
                .forEach(order -> assertThat(order.getItems()).hasSize(1));

        // One for the orders and one for all their items. The page is not full, so no count query.
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }

    @Test
    void keepsTheQuoteAmountsAndTheCartVersion() {
        Order order = orderMapper.createOrder(UUID.randomUUID(), restaurantId, PaymentMethod.CARD);
        order.setServiceFee(370L);
        order.setSmallOrderFee(500L);
        order.setTax(5442L);
        order.setPromoDiscount(3000L);
        order.setTip(1000L);
        order.setCartVersion(7L);
        orderRepository.saveAndFlush(order);
        entityManager.clear();

        Order loaded = orderRepository.findById(order.getId()).orElseThrow();

        assertThat(loaded.getServiceFee()).isEqualTo(370L);
        assertThat(loaded.getSmallOrderFee()).isEqualTo(500L);
        assertThat(loaded.getTax()).isEqualTo(5442L);
        assertThat(loaded.getPromoDiscount()).isEqualTo(3000L);
        assertThat(loaded.getTip()).isEqualTo(1000L);
        assertThat(loaded.getCartVersion()).isEqualTo(7L);
    }

    private Page<Order> find(Set<OrderStatus> statuses, PageRequest page) {
        return orderRepository.findByRestaurantIdAndStatusInAndPlacedAtIsNotNull(restaurantId, statuses, page);
    }

    private Order savePlaced(UUID restaurant, Instant placedAt) {
        Order order = orderMapper.createOrder(UUID.randomUUID(), restaurant, PaymentMethod.CARD);
        orderMapper.addItem(order, orderMapper.createItem(UUID.randomUUID(), "Burger", 15000L, 1));
        orderMapper.transitionTo(order, OrderStatus.PLACED, ActorType.PAYMENT, null, null, placedAt);
        return orderRepository.saveAndFlush(order);
    }
}

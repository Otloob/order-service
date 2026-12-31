package com.outloob.order_service.client.cart;

import com.outloob.order_service.exception.CartNotReadyForCheckoutException;
import com.outloob.order_service.exception.CartServiceUnavailableException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests CartClient against a fake cart-service: a tiny HTTP server inside the test
 * that answers whatever status and body each test sets. The real cart-service is not needed.
 */
class CartClientTest {

    /** What the real cart-service answers (shortened), including fields order does not use. */
    private static final String QUOTE_JSON = """
            {
              "userId": "u1",
              "restaurantId": "rst_1",
              "currency": "EGP",
              "version": 2,
              "lines": [{
                "lineId": "ln_1", "itemId": "itm_burger", "name": "Classic Beef Burger",
                "unitPrice": 18500, "quantity": 2, "lineTotal": 37000,
                "optionIds": [], "notes": null, "available": true
              }],
              "pricing": {
                "subtotal": 37000, "promoDiscount": 0, "deliveryFee": 1500, "serviceFee": 370,
                "smallOrderFee": 0, "tax": 5442, "tip": 0, "total": 44312
              },
              "promo": null,
              "warnings": []
            }
            """;

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final UUID orderId = UUID.randomUUID();

    private HttpServer server;
    private CartClient client;

    // What the fake cart-service answers. Each test changes these.
    private volatile int status = 200;
    private volatile String responseBody = QUOTE_JSON;
    private volatile long delayMillis;

    // What the fake cart-service received, so tests can check the request.
    private volatile String requestedMethod;
    private volatile String requestedPath;
    private volatile String requestBody;

    @BeforeEach
    void startFakeCart() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            requestedMethod = exchange.getRequestMethod();
            requestedPath = exchange.getRequestURI().getPath();
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            if (responseBody == null) {
                exchange.sendResponseHeaders(status, -1);
            } else {
                byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            }
            exchange.close();
        });
        server.start();
        client = new CartClient("http://localhost:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopFakeCart() {
        server.stop(0);
        executor.shutdownNow();
    }

    // ---------- getCheckoutQuote ----------

    @Test
    void quoteIsReadFromCart() {
        CartQuote quote = client.getCheckoutQuote("u1");

        assertThat(requestedMethod).isEqualTo("GET");
        assertThat(requestedPath).isEqualTo("/internal/v1/carts/u1/checkout-quote");
        assertThat(quote.restaurantId()).isEqualTo("rst_1");
        assertThat(quote.version()).isEqualTo(2);
        assertThat(quote.lines()).hasSize(1);
        assertThat(quote.lines().get(0).name()).isEqualTo("Classic Beef Burger");
        assertThat(quote.lines().get(0).quantity()).isEqualTo(2);
        assertThat(quote.pricing().deliveryFee()).isEqualTo(1500);
        assertThat(quote.pricing().total()).isEqualTo(44312);
    }

    @Test
    void cartNotReadyKeepsCodeAndReason() {
        status = 422;
        responseBody = """
                { "type": "about:blank", "title": "Cart cannot be checked out yet", "status": 422,
                  "code": "CART_NOT_READY_FOR_CHECKOUT", "reason": "DELIVERY_LOCATION_MISSING" }
                """;

        assertThatThrownBy(() -> client.getCheckoutQuote("u1"))
                .isInstanceOfSatisfying(CartNotReadyForCheckoutException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo("CART_NOT_READY_FOR_CHECKOUT");
                    assertThat(ex.getReason()).isEqualTo("DELIVERY_LOCATION_MISSING");
                });
    }

    @Test
    void emptyCartIsNotReady() {
        status = 422;
        responseBody = """
                { "status": 422, "code": "CART_EMPTY" }
                """;

        assertThatThrownBy(() -> client.getCheckoutQuote("u1"))
                .isInstanceOfSatisfying(CartNotReadyForCheckoutException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("CART_EMPTY"));
    }

    @Test
    void cartErrorsMeanUnavailable() {
        for (int other : new int[]{400, 404, 500, 503}) {
            status = other;
            responseBody = "{}";
            assertThatThrownBy(() -> client.getCheckoutQuote("u1"))
                    .as("status %d", other)
                    .isInstanceOf(CartServiceUnavailableException.class);
        }
    }

    @Test
    void slowCartMeansUnavailable() {
        delayMillis = 3_000; // longer than the 2 second read timeout
        assertThatThrownBy(() -> client.getCheckoutQuote("u1"))
                .isInstanceOf(CartServiceUnavailableException.class);
    }

    @Test
    void stoppedCartMeansUnavailable() {
        server.stop(0);
        assertThatThrownBy(() -> client.getCheckoutQuote("u1"))
                .isInstanceOf(CartServiceUnavailableException.class);
    }

    // ---------- consume ----------

    @Test
    void consumeSendsVersionAndOrderId() {
        status = 204;
        responseBody = null;

        assertThat(client.consume("u1", 2, orderId)).isTrue();

        assertThat(requestedMethod).isEqualTo("POST");
        assertThat(requestedPath).isEqualTo("/internal/v1/carts/u1/consume");
        assertThat(requestBody)
                .contains("\"expectedVersion\":2")
                .contains("\"orderId\":\"" + orderId + "\"");
    }

    @Test
    void consumeOfAChangedCartReturnsFalse() {
        status = 409;
        responseBody = "{ \"status\": 409, \"code\": \"CART_CHANGED_SINCE_QUOTE\" }";

        assertThat(client.consume("u1", 1, orderId)).isFalse();
    }

    @Test
    void consumeWhenCartFailsMeansUnavailable() {
        status = 500;
        responseBody = "{}";
        assertThatThrownBy(() -> client.consume("u1", 2, orderId))
                .isInstanceOf(CartServiceUnavailableException.class);

        server.stop(0);
        assertThatThrownBy(() -> client.consume("u1", 2, orderId))
                .isInstanceOf(CartServiceUnavailableException.class);
    }
}

package com.outloob.order_service.client;

import com.outloob.order_service.exception.RestaurantServiceUnavailableException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RestaurantClientTest {

    private final UUID restaurantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final ExecutorService executor = Executors.newCachedThreadPool();

    private HttpServer server;
    private RestaurantClient client;
    private volatile int status = 200;
    private volatile long delayMillis;
    private volatile String requestedPath;
    private volatile String sentUserId;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            requestedPath = exchange.getRequestURI().getPath();
            sentUserId = exchange.getRequestHeaders().getFirst("X-User-Id");
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        client = new RestaurantClient("http://localhost:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        executor.shutdownNow();
    }

    @Test
    void okMeansOwner() {
        assertThat(client.isOwner(restaurantId, userId)).isTrue();
        assertThat(requestedPath).isEqualTo("/api/merchants/restaurants/" + restaurantId);
        assertThat(sentUserId).isEqualTo(userId.toString());
    }

    @Test
    void notFoundMeansNotOwner() {
        status = 404;
        assertThat(client.isOwner(restaurantId, userId)).isFalse();
    }

    @Test
    void anyOtherAnswerMeansUnavailable() {
        for (int other : new int[]{204, 400, 401, 500, 503}) {
            status = other;
            assertUnavailable();
        }
    }

    @Test
    void slowAnswerMeansUnavailable() {
        delayMillis = 3_000;
        assertUnavailable();
    }

    @Test
    void stoppedServerMeansUnavailable() {
        server.stop(0);
        assertUnavailable();
    }

    private void assertUnavailable() {
        assertThatThrownBy(() -> client.isOwner(restaurantId, userId))
                .isInstanceOf(RestaurantServiceUnavailableException.class);
    }
}

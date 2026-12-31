package com.outloob.order_service.client;

import com.outloob.order_service.exception.RestaurantServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

/** Calls restaurant-service. */
@Slf4j
@Component
public class RestaurantClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(1);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(2);

    private final RestClient restClient;

    public RestaurantClient(@Value("${clients.restaurant.url}") String baseUrl) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build());
        requestFactory.setReadTimeout(READ_TIMEOUT);
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    /**
     * restaurant-service answers 404 both when the restaurant does not exist
     * and when it belongs to someone else, so both are {@code false} here.
     */
    public boolean isOwner(UUID restaurantId, UUID userId) {
        HttpStatusCode status;
        try {
            status = restClient.get()
                    .uri("/api/merchants/restaurants/{id}", restaurantId)
                    .header("X-User-Id", userId.toString())
                    .exchange((request, response) -> response.getStatusCode());
        } catch (RestClientException ex) {
            log.warn("restaurant-service could not be reached: {}", ex.getMessage());
            throw new RestaurantServiceUnavailableException();
        }

        if (HttpStatus.OK.isSameCodeAs(status)) {
            return true;
        }
        if (HttpStatus.NOT_FOUND.isSameCodeAs(status)) {
            return false;
        }
        log.warn("restaurant-service answered {} to the ownership check", status);
        throw new RestaurantServiceUnavailableException();
    }
}

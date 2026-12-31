package com.outloob.order_service.client.cart;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.outloob.order_service.exception.CartNotReadyForCheckoutException;
import com.outloob.order_service.exception.CartServiceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

/**
 * Calls cart-service's internal API (same style as RestaurantClient).
 * <ul>
 *   <li>422 from cart  -> {@link CartNotReadyForCheckoutException} (the customer must fix the cart)</li>
 *   <li>down / too slow / 5xx -> {@link CartServiceUnavailableException} (503, not the customer's fault)</li>
 * </ul>
 */
@Slf4j
@Component
public class CartClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(1);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(2);

    private final RestClient restClient;

    public CartClient(@Value("${clients.cart.url}") String baseUrl) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build());
        requestFactory.setReadTimeout(READ_TIMEOUT);
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    /** The priced cart to turn into an order. Called at the start of checkout. */
    public CartQuote getCheckoutQuote(String userId) {
        try {
            return restClient.get()
                    .uri("/internal/v1/carts/{userId}/checkout-quote", userId)
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> {
                        HttpStatusCode status = response.getStatusCode();
                        if (status.is2xxSuccessful()) {
                            CartQuote quote = response.bodyTo(CartQuote.class);
                            if (quote == null) throw new CartServiceUnavailableException();
                            return quote;
                        }
                        if (HttpStatus.UNPROCESSABLE_CONTENT.isSameCodeAs(status)) {
                            CartProblem problem = response.bodyTo(CartProblem.class);
                            throw problem == null
                                    ? new CartNotReadyForCheckoutException("CART_NOT_READY_FOR_CHECKOUT", null)
                                    : new CartNotReadyForCheckoutException(problem.code(), problem.reason());
                        }
                        log.warn("cart-service answered {} to checkout-quote for user {}", status, userId);
                        throw new CartServiceUnavailableException();
                    });
        } catch (RestClientException ex) {
            log.warn("cart-service could not be reached for checkout-quote: {}", ex.getMessage());
            throw new CartServiceUnavailableException();
        }
    }

    /**
     * After the payment succeeded: delete the cart if it is still the ordered version.
     *
     * @return true if the cart was deleted (or was already gone), false if the customer changed it
     *         after the order, so cart-service kept it (409). Not an error: the order is already paid.
     */
    public boolean consume(String userId, long expectedVersion, UUID orderId) {
        HttpStatusCode status;
        try {
            status = restClient.post()
                    .uri("/internal/v1/carts/{userId}/consume", userId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ConsumeRequest(expectedVersion, orderId.toString()))
                    .exchange((request, response) -> response.getStatusCode());
        } catch (RestClientException ex) {
            log.warn("cart-service could not be reached to consume the cart of order {}: {}", orderId, ex.getMessage());
            throw new CartServiceUnavailableException();
        }

        if (status.is2xxSuccessful()) {
            return true;
        }
        if (HttpStatus.CONFLICT.isSameCodeAs(status)) {
            log.info("Cart of user {} changed after order {}, cart-service kept it", userId, orderId);
            return false;
        }
        log.warn("cart-service answered {} to consume for order {}", status, orderId);
        throw new CartServiceUnavailableException();
    }

    /** Body we send to consume. */
    record ConsumeRequest(long expectedVersion, String orderId) {
    }

    /** The fields we read from cart-service's RFC 7807 error body. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record CartProblem(String code, String reason) {
    }
}

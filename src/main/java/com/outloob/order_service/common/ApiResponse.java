package com.outloob.order_service.common;

import org.springframework.data.domain.Page;

import java.time.Instant;
import java.util.List;

/** Same success format as restaurant-service. Errors use ProblemDetail instead. */
public record ApiResponse<T>(
        boolean success,
        String message,
        T data,
        Instant timestamp
) {

    public static <T> ApiResponse<T> success(T data, String message) {
        return new ApiResponse<>(true, message, data, Instant.now());
    }

    public record PageMetadata(
            int pageNumber,
            int pageSize,
            long totalElements,
            int totalPages,
            boolean isLast
    ) {
    }

    public record PagedData<E>(
            List<E> content,
            PageMetadata pagination
    ) {

        public static <E> PagedData<E> from(Page<E> page) {
            return new PagedData<>(page.getContent(), new PageMetadata(
                    page.getNumber(),
                    page.getSize(),
                    page.getTotalElements(),
                    page.getTotalPages(),
                    page.isLast()));
        }
    }
}

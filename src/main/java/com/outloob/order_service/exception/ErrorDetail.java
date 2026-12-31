package com.outloob.order_service.exception;

/** One invalid field in a request. */
public record ErrorDetail(String field, String message) {
}

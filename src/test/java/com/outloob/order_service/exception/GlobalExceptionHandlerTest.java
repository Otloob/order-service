package com.outloob.order_service.exception;

import com.outloob.order_service.entity.OrderStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new FailingController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void missingOrderIs404() throws Exception {
        mvc.perform(get("/missing").header("X-Trace-Id", "trace-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/missing"))
                .andExpect(jsonPath("$.traceId").value("trace-1"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void illegalMoveIs409() throws Exception {
        mvc.perform(get("/illegal"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_ORDER_TRANSITION"));
    }

    @Test
    void simultaneousChangeIs409() throws Exception {
        mvc.perform(get("/concurrent"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_CHANGED_CONCURRENTLY"));
    }

    @Test
    void badInputIs400() throws Exception {
        mvc.perform(get("/orders/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("id"));
        mvc.perform(post("/body").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("reason"));
        mvc.perform(post("/body").contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void springErrorsKeepTheirStatus() throws Exception {
        mvc.perform(post("/missing")).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void unexpectedErrorIs500WithoutInternalDetails() throws Exception {
        mvc.perform(get("/crash"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"));
    }

    record Body(@NotBlank String reason) {
    }

    @RestController
    static class FailingController {

        @GetMapping("/missing")
        void missing() {
            throw new OrderNotFoundException();
        }

        @GetMapping("/illegal")
        void illegal() {
            throw new IllegalOrderTransitionException(OrderStatus.DELIVERED, OrderStatus.PLACED);
        }

        @GetMapping("/concurrent")
        void concurrent() {
            throw new ObjectOptimisticLockingFailureException("Order", UUID.randomUUID());
        }

        @GetMapping("/orders/{id}")
        void byId(@PathVariable("id") UUID id) {
        }

        @PostMapping("/body")
        void body(@Valid @RequestBody Body body) {
        }

        @GetMapping("/crash")
        void crash() {
            throw new IllegalStateException("secret internal text");
        }
    }
}

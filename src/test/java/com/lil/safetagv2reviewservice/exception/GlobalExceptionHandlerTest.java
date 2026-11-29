package com.lil.safetagv2reviewservice.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlobalExceptionHandlerTest {

    @Test
    void unexpectedExceptionReturnsGenericMessage() {
        var response = new GlobalExceptionHandler()
                .handleGlobalException(new IllegalStateException("internal database details"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals("Une erreur interne est survenue.", response.getBody().get("message"));
    }
}

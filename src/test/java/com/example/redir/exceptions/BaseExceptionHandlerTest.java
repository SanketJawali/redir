package com.example.redir.exceptions;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.example.redir.dtos.ErrorResponseDto;

class BaseExceptionHandlerTest {

    private final BaseExceptionHandler exceptionHandler = new BaseExceptionHandler();

    @Test
    void returnsMethodNotAllowedForUnsupportedHttpMethod() {
        HttpRequestMethodNotSupportedException exception =
                new HttpRequestMethodNotSupportedException("POST", List.of("GET"));

        ResponseEntity<ErrorResponseDto> response = exceptionHandler.handleMethodNotSupported(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getBody().getErrorCode()).isEqualTo("METHOD_NOT_ALLOWED");
    }

    @Test
    void returnsNotFoundForUnmatchedRoute() {
        NoHandlerFoundException exception = new NoHandlerFoundException(
                "GET", "/missing", HttpHeaders.EMPTY);

        ResponseEntity<ErrorResponseDto> response = exceptionHandler.handleNotFound(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().getErrorCode()).isEqualTo("NOT_FOUND");
    }

    @Test
    void returnsNotFoundForMissingStaticResource() {
        NoResourceFoundException exception = new NoResourceFoundException(
                HttpMethod.GET, "/missing", "missing resource");

        ResponseEntity<ErrorResponseDto> response = exceptionHandler.handleNotFound(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().getErrorCode()).isEqualTo("NOT_FOUND");
    }
}

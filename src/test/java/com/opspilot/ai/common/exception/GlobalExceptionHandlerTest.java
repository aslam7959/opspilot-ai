package com.opspilot.ai.common.exception;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;

import java.lang.reflect.Method;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void shouldHandleNullDefaultMessageInMethodArgumentNotValidExceptionSafely() throws Exception {

        // Arrange
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.addError(new FieldError(
                "request",
                "title",
                null,
                false,
                null,
                null,
                null
        ));
        Method dummyMethod = GlobalExceptionHandlerTest.class.getDeclaredMethod("dummyTarget", String.class);
        MethodParameter parameter = new MethodParameter(dummyMethod, 0);
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(parameter, bindingResult);

        // Act
        ResponseEntity<ApiErrorResponse> response = handler.handleValidationException(exception);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Validation failed", response.getBody().getMessage());
        assertEquals("Invalid value", response.getBody().getFieldErrors().get("title"));
    }

    @Test
    void shouldHandleMissingServletRequestParameterWith400AndFieldError() {

        // Arrange
        MissingServletRequestParameterException exception =
                new MissingServletRequestParameterException("severity", "Severity");

        // Act
        ResponseEntity<ApiErrorResponse> response =
                handler.handleMissingServletRequestParameter(exception);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Bad Request", response.getBody().getError());
        assertEquals("Missing required parameter: severity", response.getBody().getMessage());
        assertEquals("Parameter is required", response.getBody().getFieldErrors().get("severity"));
    }

    @Test
    void shouldPreserveStatusCodeForErrorResponseException() {

        // Arrange
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_ACCEPTABLE,
                "Requested representation is not acceptable"
        );
        ErrorResponseException exception =
                new ErrorResponseException(HttpStatus.NOT_ACCEPTABLE, problemDetail, null);

        // Act
        ResponseEntity<ApiErrorResponse> response = handler.handleErrorResponseException(exception);

        // Assert
        assertEquals(HttpStatus.NOT_ACCEPTABLE, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(406, response.getBody().getStatus());
        assertEquals("Not Acceptable", response.getBody().getError());
        assertEquals("Requested representation is not acceptable", response.getBody().getMessage());
        assertTrue(response.getBody().getFieldErrors().isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldStripMethodPrefixAndHandleNullMessageInConstraintViolationException() {

        // Arrange
        ConstraintViolation<Object> violation = mock(ConstraintViolation.class);
        Path path = new Path() {
            @Override
            public java.util.Iterator<Node> iterator() {
                return java.util.Collections.emptyIterator();
            }

            @Override
            public String toString() {
                return "getIncidentHistory.size";
            }
        };
        when(violation.getPropertyPath()).thenReturn(path);
        when(violation.getMessage()).thenReturn(null);

        ConstraintViolationException exception = new ConstraintViolationException(Set.of(violation));

        // Act
        ResponseEntity<ApiErrorResponse> response = handler.handleConstraintViolation(exception);

        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Invalid value", response.getBody().getFieldErrors().get("size"));
    }

    @Test
    void shouldReturnSafe409ForDataIntegrityViolationWithoutLeakingDetails() {

        // Arrange
        DataIntegrityViolationException exception =
                new DataIntegrityViolationException("duplicate key value violates unique constraint uq_secret");

        // Act
        ResponseEntity<ApiErrorResponse> response = handler.handleDataIntegrityViolation(exception);

        // Assert
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(409, response.getBody().getStatus());
        assertEquals("Conflict", response.getBody().getError());
        assertEquals(
                "Request could not be completed due to a data integrity conflict.",
                response.getBody().getMessage()
        );
        assertTrue(response.getBody().getFieldErrors().isEmpty());
    }

    @Test
    void shouldReturnSafe401ForAuthenticationExceptionWithoutLeakingDetails() {

        // Arrange
        AuthenticationException exception =
                new BadCredentialsException("Authentication identity is not registered for alice@example.com");

        // Act
        ResponseEntity<ApiErrorResponse> response = handler.handleAuthenticationException(exception);

        // Assert
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(401, response.getBody().getStatus());
        assertEquals("Unauthorized", response.getBody().getError());
        assertEquals(
                "Authentication failed. Please check your credentials.",
                response.getBody().getMessage()
        );
        assertFalse(response.getBody().getMessage().contains("not registered"));
        assertFalse(response.getBody().getMessage().contains("alice@example.com"));
        assertTrue(response.getBody().getFieldErrors().isEmpty());
    }

    @Test
    void shouldReturnIdenticalGeneric401ForInactiveAccountAuthenticationException() {

        // Arrange
        AuthenticationException exception =
                new BadCredentialsException("User account is not active");

        // Act
        ResponseEntity<ApiErrorResponse> response = handler.handleAuthenticationException(exception);

        // Assert
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(401, response.getBody().getStatus());
        assertEquals("Unauthorized", response.getBody().getError());
        assertEquals(
                "Authentication failed. Please check your credentials.",
                response.getBody().getMessage()
        );
        assertFalse(response.getBody().getMessage().contains("not active"));
        assertTrue(response.getBody().getFieldErrors().isEmpty());
    }

    @Test
    void shouldReturnSafe403ForAccessDeniedExceptionWithoutLeakingDetails() {

        // Arrange
        AccessDeniedException exception =
                new AccessDeniedException("User does not have an active membership in organization 42");

        // Act
        ResponseEntity<ApiErrorResponse> response = handler.handleAccessDeniedException(exception);

        // Assert
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(403, response.getBody().getStatus());
        assertEquals("Forbidden", response.getBody().getError());
        assertEquals(
                "You do not have permission to perform this action.",
                response.getBody().getMessage()
        );
        assertFalse(response.getBody().getMessage().contains("membership"));
        assertFalse(response.getBody().getMessage().contains("42"));
        assertTrue(response.getBody().getFieldErrors().isEmpty());
    }

    @SuppressWarnings("unused")
    private void dummyTarget(String value) {
        // Used only to construct a valid MethodParameter for MethodArgumentNotValidException tests
    }
}

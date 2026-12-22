package com.opspilot.ai.tenant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TenantContextTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void shouldStoreAndRetrieveValidOrganizationId() {
        TenantContext.setCurrentOrganizationId(42L);

        assertEquals(42L, TenantContext.getCurrentOrganizationId());
        assertEquals(42L, TenantContext.getRequiredOrganizationId());
    }

    @Test
    void shouldRejectNullOrganizationId() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> TenantContext.setCurrentOrganizationId(null)
        );

        assertEquals("Invalid organization ID", exception.getMessage());
        assertNull(TenantContext.getCurrentOrganizationId());
    }

    @Test
    void shouldRejectZeroOrganizationId() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> TenantContext.setCurrentOrganizationId(0L)
        );

        assertEquals("Invalid organization ID", exception.getMessage());
        assertNull(TenantContext.getCurrentOrganizationId());
    }

    @ParameterizedTest
    @ValueSource(longs = {-1L, -100L, Long.MIN_VALUE})
    void shouldRejectNegativeOrganizationId(long invalidOrganizationId) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> TenantContext.setCurrentOrganizationId(invalidOrganizationId)
        );

        assertEquals("Invalid organization ID", exception.getMessage());
        assertNull(TenantContext.getCurrentOrganizationId());
    }

    @Test
    void shouldThrowIllegalStateExceptionWhenRequiredOrganizationContextIsMissing() {
        assertNull(TenantContext.getCurrentOrganizationId());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                TenantContext::getRequiredOrganizationId
        );

        assertEquals("No active organization found in the current context", exception.getMessage());
    }

    @Test
    void shouldClearOrganizationContext() {
        TenantContext.setCurrentOrganizationId(10L);
        assertEquals(10L, TenantContext.getCurrentOrganizationId());

        TenantContext.clear();

        assertNull(TenantContext.getCurrentOrganizationId());
        assertThrows(IllegalStateException.class, TenantContext::getRequiredOrganizationId);
    }

    @Test
    void shouldReplaceExistingOrganizationContextWithAnotherValidOrganizationId() {
        TenantContext.setCurrentOrganizationId(10L);
        assertEquals(10L, TenantContext.getCurrentOrganizationId());

        TenantContext.setCurrentOrganizationId(25L);

        assertEquals(25L, TenantContext.getCurrentOrganizationId());
        assertEquals(25L, TenantContext.getRequiredOrganizationId());
    }

    @Test
    void shouldIsolateOrganizationContextAcrossThreads() throws InterruptedException {
        TenantContext.setCurrentOrganizationId(10L);

        AtomicReference<Long> initialWorkerValue = new AtomicReference<>();
        AtomicReference<Long> updatedWorkerValue = new AtomicReference<>();

        Thread worker = new Thread(() -> {
            try {
                initialWorkerValue.set(TenantContext.getCurrentOrganizationId());
                TenantContext.setCurrentOrganizationId(99L);
                updatedWorkerValue.set(TenantContext.getRequiredOrganizationId());
            } finally {
                TenantContext.clear();
            }
        });

        worker.start();
        worker.join();

        assertNull(initialWorkerValue.get());
        assertEquals(99L, updatedWorkerValue.get());
        assertEquals(10L, TenantContext.getRequiredOrganizationId());
    }
}


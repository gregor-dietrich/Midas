package de.vptr.midas.api.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PerformanceMonitorTest {

    @Test
    void testTime_supplier_returnsValue() {
        final String result = PerformanceMonitor.time("test-op", () -> "hello");

        assertEquals("hello", result);
    }

    @Test
    void testTime_supplier_propagatesException() {
        final RuntimeException expected = new RuntimeException("supplier failed");

        final RuntimeException thrown =
                assertThrows(RuntimeException.class, () -> PerformanceMonitor.time("failing-op", () -> {
                    throw expected;
                }));

        assertSame(expected, thrown);
    }
}

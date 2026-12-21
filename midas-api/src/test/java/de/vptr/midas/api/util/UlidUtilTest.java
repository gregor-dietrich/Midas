package de.vptr.midas.api.util;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

class UlidUtilTest {

    @Test
    void generate_shouldReturnNonNullString() {
        assertNotNull(UlidUtil.generate());
    }
}

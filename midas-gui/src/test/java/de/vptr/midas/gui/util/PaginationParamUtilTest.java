package de.vptr.midas.gui.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PaginationParamUtilTest {

    @Test
    void sanitizePage_shouldClampNegativeAndNullToZero() {
        assertThat(PaginationParamUtil.sanitizePage(null)).isEqualTo(0);
        assertThat(PaginationParamUtil.sanitizePage(-4)).isEqualTo(0);
        assertThat(PaginationParamUtil.sanitizePage(3)).isEqualTo(3);
    }

    @Test
    void sanitizeSize_shouldApplyDefaultAndCap() {
        assertThat(PaginationParamUtil.sanitizeSize(null)).isEqualTo(20);
        assertThat(PaginationParamUtil.sanitizeSize(0)).isEqualTo(20);
        assertThat(PaginationParamUtil.sanitizeSize(-2)).isEqualTo(20);
        assertThat(PaginationParamUtil.sanitizeSize(200)).isEqualTo(100);
        assertThat(PaginationParamUtil.sanitizeSize(25)).isEqualTo(25);
    }

    @Test
    void sanitizeRecentLimit_shouldApplyDefaultAndCap() {
        assertThat(PaginationParamUtil.sanitizeRecentLimit(0)).isEqualTo(10);
        assertThat(PaginationParamUtil.sanitizeRecentLimit(-8)).isEqualTo(10);
        assertThat(PaginationParamUtil.sanitizeRecentLimit(150)).isEqualTo(100);
        assertThat(PaginationParamUtil.sanitizeRecentLimit(30)).isEqualTo(30);
    }

    @ParameterizedTest(name = "{0} items take {1} requests")
    @CsvSource({ "0,1", "7,1", "100,2", "107,2", "200,3" })
    void fetchAllPages_shouldRequestPagesUntilOneIsShort(final int total, final int requests) {
        final var stored = IntStream.range(0, total).boxed().toList();
        final List<Integer> requestedPages = new ArrayList<>();

        final var fetched = PaginationParamUtil.fetchAllPages((page, size) -> {
            assertThat(size).isEqualTo(100);
            requestedPages.add(page);
            return stored.stream().skip((long) page * size).limit(size).toList();
        });

        assertThat(fetched).isEqualTo(stored);
        assertThat(requestedPages).isEqualTo(IntStream.range(0, requests).boxed().toList());
    }
}

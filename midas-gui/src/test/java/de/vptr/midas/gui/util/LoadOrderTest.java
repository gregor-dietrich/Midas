package de.vptr.midas.gui.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LoadOrderTest {

    private final LoadOrder order = new LoadOrder();

    @Test
    void show_shouldAcceptEveryLoad_thatFinishesInOrder() {
        final var first = this.order.start();
        final var second = this.order.start();

        assertThat(this.order.show(first)).isTrue();
        assertThat(this.order.show(second)).isTrue();
    }

    @Test
    void show_shouldRefuseTheOlderLoad_whenTheNewerOneWasShown() {
        final var first = this.order.start();
        final var second = this.order.start();

        assertThat(this.order.show(second)).isTrue();
        assertThat(this.order.isOvertaken(first)).isTrue();
        assertThat(this.order.show(first)).isFalse();
    }

    @Test
    void show_shouldAcceptAnOlderLoad_whenTheNewerOneFailed() {
        final var first = this.order.start();
        final var failed = this.order.start();

        assertThat(this.order.isOvertaken(failed)).isFalse();
        assertThat(this.order.show(first)).isTrue();
    }

    @Test
    void overtakeAll_shouldRefuseEveryStartedLoad_butNoLaterOne() {
        final var first = this.order.start();
        final var second = this.order.start();

        this.order.overtakeAll();

        assertThat(this.order.show(first)).isFalse();
        assertThat(this.order.show(second)).isFalse();
        assertThat(this.order.show(this.order.start())).isTrue();
    }
}

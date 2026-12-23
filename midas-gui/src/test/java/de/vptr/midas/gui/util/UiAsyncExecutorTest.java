package de.vptr.midas.gui.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.Command;

class UiAsyncExecutorTest {

    @Test
    void dispatch_shouldRunUiCallback_whenUiAttached() {
        final var ui = mock(UI.class);
        final var executed = new AtomicBoolean(false);

        when(ui.isAttached()).thenReturn(true);
        doAnswer(invocation -> {
            invocation.getArgument(0, Command.class).execute();
            return null;
        }).when(ui).access(any(Command.class));

        UiAsyncExecutor.dispatch(ui, () -> executed.set(true), null);

        assertThat(executed.get()).isTrue();
    }

    @Test
    void dispatch_shouldRouteDetachedErrors_whenUiMissing() {
        final var failure = new RuntimeException("boom");

        try (MockedStatic<MidasErrorHandler> errorHandlerMock = mockStatic(MidasErrorHandler.class)) {
            UiAsyncExecutor.dispatch(null, () -> {
            }, failure);

            errorHandlerMock.verify(() -> MidasErrorHandler.handleDetached(failure));
        }
    }

    @Test
    void dispatch_shouldRouteDetachedErrors_whenUiAccessFails() {
        final var ui = mock(UI.class);
        final var failure = new RuntimeException("boom");

        when(ui.isAttached()).thenReturn(true);
        doThrow(new IllegalStateException("detached")).when(ui).access(any(Command.class));

        final var callbackExecuted = new AtomicBoolean(false);
        try (MockedStatic<MidasErrorHandler> errorHandlerMock = mockStatic(MidasErrorHandler.class)) {
            UiAsyncExecutor.dispatch(ui, () -> callbackExecuted.set(true), failure);

            assertThat(callbackExecuted).isFalse();
            errorHandlerMock.verify(() -> MidasErrorHandler.handleDetached(failure));
        }
    }
}

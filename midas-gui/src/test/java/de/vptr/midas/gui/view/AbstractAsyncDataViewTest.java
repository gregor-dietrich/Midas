package de.vptr.midas.gui.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.util.LoadOrder;
import de.vptr.midas.gui.util.MidasErrorHandler;
import de.vptr.midas.gui.util.NotificationUtil;

class AbstractAsyncDataViewTest extends AbstractUiTestBase {

    /** Concrete subclass for testing the abstract base */
    private static final class TestAsyncDataView extends AbstractAsyncDataView {
        private final LoadOrder order = new LoadOrder();

        void testSearch(final Consumer<Object> onSuccess, final Runnable onEnd) {
            this.searchLatestAsync(this.order, Object::new, onSuccess, onEnd);
        }

        <T> void testLoadWithErrorHandler(final Supplier<T> loader, final Consumer<T> onSuccess,
                final Consumer<Throwable> onError) {
            this.loadDataAsync(loader, onSuccess, onError);
        }
    }

    @Test
    void loadDataAsync_shouldCallOnSuccess_withCustomErrorHandler() throws Exception {
        final var view = new TestAsyncDataView();
        final var result = new AtomicReference<Integer>();
        final var latch = new CountDownLatch(1);

        view.testLoadWithErrorHandler(() -> 42, value -> {
            result.set(value);
            latch.countDown();
        }, ignore -> {
        });

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(result.get()).isEqualTo(42);
    }

    @Test
    void loadDataAsync_shouldCallCustomErrorHandler_whenLoaderThrows() throws Exception {
        final var view = new TestAsyncDataView();
        final var errorRef = new AtomicReference<Throwable>();
        final var latch = new CountDownLatch(1);

        view.testLoadWithErrorHandler(() -> {
            throw new IllegalStateException("custom error");
        }, ignore -> {
        }, error -> {
            errorRef.set(error);
            latch.countDown();
        });

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(errorRef.get()).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchLatestAsync_shouldOnlyEndOrReportAnExpiredSession_whenTheLoadIsOvertaken() {
        final var view = spy(new TestAsyncDataView());
        final ArgumentCaptor<Consumer<Object>> loaded = ArgumentCaptor.forClass(Consumer.class);
        final ArgumentCaptor<Consumer<Throwable>> failed = ArgumentCaptor.forClass(Consumer.class);
        doNothing().when(view).loadDataAsync(any(), loaded.capture(), failed.capture(), anyInt());
        final var shown = new ArrayList<>();
        final var ended = new AtomicInteger();
        for (int i = 0; i < 3; i++) {
            view.testSearch(shown::add, ended::incrementAndGet);
        }

        loaded.getAllValues().get(2).accept("newest");
        loaded.getAllValues().get(0).accept("overtaken");
        failed.getAllValues().get(1).accept(new ServiceException("Backend request failed"));

        assertThat(shown).containsExactly("newest");
        assertThat(ended).hasValue(3);
        this.notificationMock.verifyNoInteractions();

        failed.getAllValues().get(0).accept(new CompletionException(new AuthenticationException("Session expired")));

        verify(this.ui).navigate(LoginView.class, LoginView.EXPIRED);
    }

    @Test
    void searchLatestAsync_shouldReportAnError_whenNoNewerLoadWasShown() {
        final var view = spy(new TestAsyncDataView());
        final ArgumentCaptor<Consumer<Throwable>> failed = ArgumentCaptor.captor();
        doNothing().when(view).loadDataAsync(any(), any(), failed.capture(), anyInt());
        view.testSearch(ignore -> {
        }, () -> {
        });

        failed.getValue().accept(new ServiceException("Search failed"));

        this.notificationMock.verify(() -> NotificationUtil.showError(any(String.class)));
    }

    @Test
    void getAuthFailureRunnable_shouldOpenTheLoginAsExpired() {
        final var view = spy(new TestAsyncDataView());
        doReturn(Optional.of(this.ui)).when(view).getUI();

        view.getAuthFailureRunnable().run();

        verify(this.ui).navigate(LoginView.class, LoginView.EXPIRED);
    }

    @Test
    void loadDataAsync_shouldReturnCorrectType() throws Exception {
        final var view = new TestAsyncDataView();
        final var result = new AtomicReference<String>();
        final var latch = new CountDownLatch(1);

        view.testLoadWithErrorHandler(() -> "async result", value -> {
            result.set(value);
            latch.countDown();
        }, ignore -> {
        });

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(result.get()).isEqualTo("async result");
    }

    @Test
    void loadDataAsync_shouldTimeoutWithCustomErrorHandler() throws Exception {
        final var view = new TestAsyncDataView();
        final var errorRef = new AtomicReference<Throwable>();
        final var latch = new CountDownLatch(1);

        view.loadDataAsync(() -> {
            try {
                Thread.sleep(1500);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return 42;
        }, ignore -> {
        }, error -> {
            errorRef.set(error);
            latch.countDown();
        }, 1);

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(MidasErrorHandler.unwrapAsyncThrowable(errorRef.get())).isInstanceOf(TimeoutException.class);
    }
}

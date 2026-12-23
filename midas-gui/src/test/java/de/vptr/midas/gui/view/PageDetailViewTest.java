package de.vptr.midas.gui.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.router.BeforeEnterEvent;

import de.vptr.midas.gui.dto.PageResponseDto;

class PageDetailViewTest extends AbstractUiTestBase {

    @Test
    @SuppressWarnings("unchecked")
    void reusedView_shouldNotShowThePreviousPage_thatArrivesLate() {
        final var view = spy(new PageDetailView());
        final ArgumentCaptor<Consumer<Optional<PageResponseDto>>> loaded = ArgumentCaptor.forClass(Consumer.class);
        doNothing().when(view).loadDataAsync(any(), loaded.capture(), any(), anyInt());

        for (final var id : List.of("01J00000000000000000000001", "01J00000000000000000000002")) {
            view.identifier = id;
            view.onBeforeEnterAuthenticated(mock(BeforeEnterEvent.class));
        }
        verify(view, times(2)).loadDataAsync(any(), any(), any(), anyInt());

        // The newer load has not been shown yet: the older one is dropped for the switch alone
        loaded.getAllValues().get(0).accept(page("Previous"));
        loaded.getAllValues().get(1).accept(page("Current"));

        assertThat(view.getChildren().filter(H2.class::isInstance).map(child -> ((H2) child).getText()))
                .containsExactly("Current");
    }

    private static Optional<PageResponseDto> page(final String title) {
        final var page = new PageResponseDto();
        page.setTitle(title);
        return Optional.of(page);
    }
}

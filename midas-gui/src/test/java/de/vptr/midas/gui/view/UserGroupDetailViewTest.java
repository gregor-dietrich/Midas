package de.vptr.midas.gui.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.RouteParameters;

import de.vptr.midas.gui.dto.UserDto;
import de.vptr.midas.gui.dto.UserGroupResponseDto;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.AuthService;
import de.vptr.midas.gui.util.UiTestUtil;

@SuppressWarnings("UnnecessaryAssignment")
class UserGroupDetailViewTest extends AbstractUiTestBase {

    @Test
    void reusedView_shouldShowTheNewGroupsMembers_andNoLateErrorOfThePreviousOnes() {
        final var view = spy(new UserGroupDetailView());
        view.authService = mock(AuthService.class);
        when(view.authService.isAuthenticated()).thenReturn(true);
        final ArgumentCaptor<Consumer<Object>> loaded = ArgumentCaptor.captor();
        final ArgumentCaptor<Consumer<Throwable>> failed = ArgumentCaptor.captor();
        doNothing().when(view).loadDataAsync(any(), loaded.capture(), failed.capture(), anyInt());
        final var member = new UserDto();

        enter(view, "previous");
        loaded.getAllValues().get(0).accept(new UserGroupResponseDto().publicId("g1").name("Previous"));
        enter(view, "current");
        assertThat(UiTestUtil.findComponents(view, Grid.class)).isEmpty();
        failed.getAllValues().get(1).accept(new ServiceException("Late"));
        loaded.getAllValues().get(2).accept(new UserGroupResponseDto().publicId("g2").name("Current"));
        loaded.getAllValues().get(3).accept(List.of(member));

        this.notificationMock.verifyNoInteractions();
        final Grid<?> grid = UiTestUtil.findComponent(view, Grid.class, ignore -> true);
        assertThat(grid.getListDataView().getItems().<Object>map(item -> item)).containsExactly(member);
    }

    private static void enter(final UserGroupDetailView view, final String group) {
        final var event = mock(BeforeEnterEvent.class);
        when(event.getRouteParameters()).thenReturn(new RouteParameters("identifier", group));
        view.beforeEnter(event);
    }
}

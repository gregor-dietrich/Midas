package de.vptr.midas.gui.view;

import static de.vptr.midas.gui.util.UiTestUtil.findComponent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

import jakarta.annotation.Nullable;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.data.provider.ListDataProvider;
import com.vaadin.flow.router.BeforeEnterEvent;

import de.vptr.midas.gui.component.UserPicker;
import de.vptr.midas.gui.component.layout.UserFilterLayout;
import de.vptr.midas.gui.dto.UserRankDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.AuthService;
import de.vptr.midas.gui.service.UserRankService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.MockDataUtil;
import de.vptr.midas.gui.util.NotificationUtil;

@SuppressWarnings("UnnecessaryAssignment")
class AbstractAdminEntityViewTest extends AbstractUiTestBase {

    @Mock
    private UserService userService;

    @Mock
    private UserRankService userRankService;

    private TestAdminEntityView view;

    private static final class TestAdminEntityView extends AbstractAdminEntityView<String> {
        @Nullable
        private String filteredUser;
        private boolean entered;

        @Override
        protected void onBeforeEnterAuthenticated() {
            this.entered = true;
        }

        @Override
        protected String getViewTitle() {
            return "Test";
        }

        @Override
        protected Class<String> getEntityClass() {
            return String.class;
        }

        @Override
        protected void configureGrid(final Grid<String> grid) {
        }

        @Override
        protected void initAdditionalComponents() {
        }

        @Override
        protected void setupLazyDataProvider() {
        }

        @Override
        protected void executeSearch() {
        }

        @Override
        protected String getSearchPlaceholder() {
            return "";
        }

        @Override
        protected String getSearchButtonText() {
            return "";
        }

        @Override
        protected HorizontalLayout createButtonLayout() {
            return new HorizontalLayout();
        }

        @Override
        protected String getEntityNameSingle() {
            return "Test";
        }

        @Override
        protected void executeDateRangeFilter(final LocalDate startDate, final LocalDate endDate) {
        }

        @Override
        protected void executeUserFilter(final String userPublicId) {
            this.filteredUser = userPublicId;
        }

        void triggerFilterByDateRange() {
            this.filterByDateRange();
        }

        void setPickers(final DatePicker start, final DatePicker end) {
            this.startDatePicker = start;
            this.endDatePicker = end;
        }
    }

    @BeforeEach
    void setUp() {
        this.view = new TestAdminEntityView();
        this.view.userService = this.userService;
        this.view.userRankService = this.userRankService;
    }

    @Test
    void handleDeletion_shouldOpenTheLoginAsExpired_withoutNotification() {
        final var spied = spy(this.view);
        doReturn(Optional.of(this.ui)).when(spied).getUI();

        spied.handleDeletion(() -> {
            throw new AuthenticationException("Session expired");
        });

        verify(this.ui).navigate(LoginView.class, LoginView.EXPIRED);
        this.notificationMock.verifyNoInteractions();
    }

    @Test
    void filterByDateRange_shouldShowWarning_whenDatesAreNull() {
        final var start = new DatePicker();
        final var end = new DatePicker();
        this.view.setPickers(start, end);

        this.view.triggerFilterByDateRange();

        this.notificationMock.verify(() -> NotificationUtil.showWarning("Please select both start and end dates"));
    }

    @Test
    void filterByDateRange_shouldShowWarning_whenStartDateAfterEndDate() {
        final var start = new DatePicker();
        start.setValue(LocalDate.now(ZoneId.systemDefault()).plusDays(1));
        final var end = new DatePicker();
        end.setValue(LocalDate.now(ZoneId.systemDefault()));
        this.view.setPickers(start, end);

        this.view.triggerFilterByDateRange();

        this.notificationMock.verify(() -> NotificationUtil.showWarning("Start date must be before end date"));
    }

    @Test
    void userFilter_shouldPassTheSelectedUsersPublicId() {
        this.buildUiFor(rank(true, false));
        findComponent(this.view, UserPicker.class, picker -> true)
                .setValue(MockDataUtil.createUserResponseDto("01J0USER", "anna", "anna@example.org"));

        this.clickUserFilter();

        assertThat(this.view.filteredUser).isEqualTo("01J0USER");
    }

    @Test
    void userFilter_shouldWarn_withoutSelection() {
        this.buildUiFor(rank(true, false));

        this.clickUserFilter();

        this.notificationMock.verify(() -> NotificationUtil.showWarning("Please select a user"));
        assertThat(this.view.filteredUser).isNull();
    }

    @ParameterizedTest
    @CsvSource({ "false, false, false", "true, false, true", "false, true, true" })
    void userFilter_shouldShow_onlyToRanksThatMayLookUpUsers(final boolean edit, final boolean delete,
            final boolean visible) {
        this.buildUiFor(rank(edit, delete));

        assertThat(findComponent(this.view, UserFilterLayout.class, layout -> true).isVisible()).isEqualTo(visible);
    }

    @Test
    void beforeEnter_shouldForwardToTheLoginAsExpired_whenTheRankFindsTheSessionExpired() {
        final var event = this.enterWhenTheRankFailsWith(new AuthenticationException("Session expired"));

        verify(event).forwardTo(LoginView.class, LoginView.EXPIRED);
        assertThat(this.view.entered).isFalse();
    }

    @Test
    void beforeEnter_shouldOpenWithoutTheUserFilter_whenTheRankCannotBeRead() {
        final var event = this.enterWhenTheRankFailsWith(new ServiceException("Backend down"));

        verifyNoInteractions(event);
        assertThat(this.view.entered).isTrue();
        assertThat(findComponent(this.view, UserFilterLayout.class, layout -> true).isVisible()).isFalse();
    }

    private BeforeEnterEvent enterWhenTheRankFailsWith(final RuntimeException failure) {
        this.view.authService = mock(AuthService.class);
        when(this.view.authService.isAuthenticated()).thenReturn(true);
        when(this.userRankService.getCurrentUserRank()).thenThrow(failure);
        final var event = mock(BeforeEnterEvent.class);
        this.view.beforeEnter(event);
        return event;
    }

    @Test
    @SuppressWarnings("unchecked")
    void lateLoads_shouldReplaceNeitherTheNewerSearch_norTheLazyProvider() {
        final var spied = spy(this.view);
        final ArgumentCaptor<Consumer<List<String>>> loaded = ArgumentCaptor.forClass(Consumer.class);
        doNothing().when(spied).loadDataAsync(any(), loaded.capture(), any(), anyInt());
        when(this.userRankService.getCurrentUserRank()).thenReturn(rank(false, false));
        spied.buildUi();
        final var grid = Objects.requireNonNull(spied.grid);
        final var searchButton = Objects.requireNonNull(spied.searchButton);

        spied.loadGridAsync(List::of);
        spied.executeAsyncSearch("query", query -> List.of());
        loaded.getAllValues().get(1).accept(List.of("found"));
        loaded.getAllValues().get(0).accept(List.of("filtered"));

        assertThat(grid.getListDataView().getItems()).containsExactly("found");
        assertThat(searchButton.isEnabled()).isTrue();

        spied.executeAsyncSearch("query", query -> List.of());
        assertThat(searchButton.isEnabled()).isFalse();
        spied.setLazyItems(query -> Stream.of("lazy"));
        loaded.getAllValues().get(2).accept(List.of("found late"));

        assertThat(grid.getDataProvider()).isNotInstanceOf(ListDataProvider.class);
        assertThat(searchButton.isEnabled()).isTrue();
    }

    private static UserRankDto rank(final boolean edit, final boolean delete) {
        final var rank = new UserRankDto();
        rank.setUserEdit(edit);
        rank.setUserDelete(delete);
        return rank;
    }

    private void buildUiFor(final UserRankDto rank) {
        when(this.userRankService.getCurrentUserRank()).thenReturn(rank);
        this.view.buildUi();
    }

    private void clickUserFilter() {
        findComponent(this.view, Button.class,
                button -> button.getTooltip() != null && "Filter by User".equals(button.getTooltip().getText()))
                .click();
    }
}

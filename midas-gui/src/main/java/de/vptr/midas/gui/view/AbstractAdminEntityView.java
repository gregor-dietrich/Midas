package de.vptr.midas.gui.view;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

import jakarta.annotation.Nullable;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.provider.CallbackDataProvider;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;

import de.vptr.midas.gui.component.UserPicker;
import de.vptr.midas.gui.component.layout.DateFilterLayout;
import de.vptr.midas.gui.component.layout.SearchLayout;
import de.vptr.midas.gui.component.layout.UserFilterLayout;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.AuthService;
import de.vptr.midas.gui.service.UserRankService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.LoadOrder;
import de.vptr.midas.gui.util.LogSanitizer;
import de.vptr.midas.gui.util.NotificationUtil;

/** Abstract base class for admin entity management views. */
public abstract class AbstractAdminEntityView<T> extends AbstractAsyncDataView implements BeforeEnterObserver {

    private final Logger log = Logger.getLogger(this.getClass());

    @Inject
    protected transient AuthService authService;

    @Inject
    protected transient UserService userService;

    @Inject
    protected transient UserRankService userRankService;

    @Nullable
    protected Grid<T> grid;
    @Nullable
    protected TextField searchField;
    @Nullable
    protected Button searchButton;
    @Nullable
    protected DatePicker startDatePicker;
    @Nullable
    protected DatePicker endDatePicker;
    @Nullable
    protected UserPicker userPicker;

    private final LoadOrder gridLoads = new LoadOrder();

    protected AbstractAdminEntityView() {
        this.setSizeFull();
        this.setPadding(true);
        this.setSpacing(true);
    }

    @Override
    public void beforeEnter(final BeforeEnterEvent event) {
        if (!this.authService.isAuthenticated()) {
            event.forwardTo(LoginView.class);
            return;
        }

        try {
            this.buildUi();
        } catch (final AuthenticationException ignore) {
            event.forwardTo(LoginView.class, LoginView.EXPIRED);
            return;
        }
        this.onBeforeEnterAuthenticated();
    }

    protected abstract void onBeforeEnterAuthenticated();

    protected void buildUi() {
        this.removeAll();

        final var header = new H2(this.getViewTitle());
        final var searchLayout = this.createSearchLayout();
        final var buttonLayout = this.createButtonLayout();

        this.grid = new Grid<>(this.getEntityClass(), false);
        this.grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        this.grid.setSizeFull();
        this.configureGrid(this.grid);

        this.initAdditionalComponents();

        this.add(header, searchLayout, buttonLayout, Objects.requireNonNull(this.grid));
    }

    protected abstract String getViewTitle();

    protected abstract Class<T> getEntityClass();

    protected abstract void configureGrid(Grid<T> grid);

    /**
     * Creates what the view needs besides the grid, such as its dialogs; called once per {@link #buildUi()}.
     */
    protected abstract void initAdditionalComponents();

    protected HorizontalLayout createSearchLayout() {
        final var searchLayout = new SearchLayout(e -> {
            if (e.getValue() == null || e.getValue().trim().isEmpty()) {
                this.setupLazyDataProvider();
            }
        }, ignore -> this.executeSearch(), this.getSearchPlaceholder(), this.getSearchButtonText());

        this.searchButton = searchLayout.getButton();
        this.searchField = searchLayout.getTextfield();

        this.addCustomFilterLayouts(searchLayout);

        return searchLayout;
    }

    protected abstract void setupLazyDataProvider();

    protected abstract void executeSearch();

    protected abstract String getSearchPlaceholder();

    protected abstract String getSearchButtonText();

    protected void addCustomFilterLayouts(final SearchLayout searchLayout) {
        if (this.hasDateAndUserFilters()) {
            final var dateFilterLayout = new DateFilterLayout(ignore -> this.filterByDateRange());
            this.startDatePicker = dateFilterLayout.getStartDatePicker();
            this.endDatePicker = dateFilterLayout.getEndDatePicker();

            final var userFilterLayout = this.createUserFilterLayout();

            this.appendExtraFilters(searchLayout, dateFilterLayout, userFilterLayout);
        }
    }

    protected void appendExtraFilters(final SearchLayout searchLayout, final DateFilterLayout dateFilterLayout,
            final UserFilterLayout userFilterLayout) {
        searchLayout.add(dateFilterLayout, userFilterLayout);
    }

    /**
     * Creates the filter by user, hidden from a rank the API does not let look up users, or if the rank is unknown.
     */
    protected UserFilterLayout createUserFilterLayout() {
        final var layout = new UserFilterLayout(ignore -> this.filterByUser(), this.userService);
        layout.setVisible(this.mayLookUpUsers());
        this.userPicker = layout.getUserPicker();
        return layout;
    }

    private boolean mayLookUpUsers() {
        try {
            final var rank = this.userRankService.getCurrentUserRank();
            return rank.canEditUser() || rank.canDeleteUser();
        } catch (final ServiceException ignore) {
            return false;
        }
    }

    protected boolean hasDateAndUserFilters() {
        return true;
    }

    protected abstract HorizontalLayout createButtonLayout();

    protected void filterByDateRange() {
        final var start = Objects.requireNonNull(this.startDatePicker);
        final var end = Objects.requireNonNull(this.endDatePicker);

        final LocalDate startDate = start.getValue();
        final LocalDate endDate = end.getValue();

        start.setInvalid(false);
        end.setInvalid(false);

        if (startDate == null || endDate == null) {
            if (startDate == null) {
                start.setInvalid(true);
                start.setErrorMessage("Start date is required");
            }
            if (endDate == null) {
                end.setInvalid(true);
                end.setErrorMessage("End date is required");
            }
            NotificationUtil.showWarning("Please select both start and end dates");
            return;
        }

        if (startDate.isAfter(endDate)) {
            start.setInvalid(true);
            end.setInvalid(true);
            final String msg = "Start date must be before end date";
            start.setErrorMessage(msg);
            end.setErrorMessage(msg);
            NotificationUtil.showWarning(msg);
            return;
        }

        this.executeDateRangeFilter(startDate, endDate);
    }

    /**
     * Called when the user triggers a date-range filter. Only invoked when {@link #hasDateAndUserFilters()} returns
     * {@code true}.
     */
    protected abstract void executeDateRangeFilter(LocalDate startDate, LocalDate endDate);

    protected void filterByUser() {
        final var user = Objects.requireNonNull(this.userPicker).getValue();
        if (user == null) {
            NotificationUtil.showWarning("Please select a user");
            return;
        }

        this.executeUserFilter(Objects.requireNonNull(user.getPublicId()));
    }

    /**
     * Called when the user triggers the user filter. Only invoked when {@link #hasDateAndUserFilters()} returns
     * {@code true}.
     */
    protected abstract void executeUserFilter(String userPublicId);

    protected void handleDeletion(final Runnable deleteAction) {
        try {
            deleteAction.run();
            NotificationUtil.showSuccess(this.getEntityNameSingle() + " deleted successfully");
            this.setupLazyDataProvider();
        } catch (final AuthenticationException e) {
            this.getUI().ifPresent(LoginView::openAfterExpiry);
        } catch (final ServiceException e) {
            NotificationUtil.showError(e,
                    "Deleting " + this.getEntityNameSingle().toLowerCase(Locale.ROOT) + " failed. Please try again.");
        } catch (final RuntimeException e) {
            this.log.errorf(e, "Unexpected error deleting %s",
                    LogSanitizer.sanitize(this.getEntityNameSingle().toLowerCase(Locale.ROOT)));
            NotificationUtil.showError("Unexpected error occurred");
        }
    }

    protected abstract String getEntityNameSingle();

    /** Loads a list into the grid, unless a newer one has been shown by then. */
    protected void loadGridAsync(final Supplier<List<T>> loader) {
        this.loadLatestAsync(this.gridLoads, loader, items -> Objects.requireNonNull(this.grid).setItems(items));
    }

    /** Lets the grid fetch its items page by page, which replaces whatever is still loading. */
    protected void setLazyItems(final CallbackDataProvider.FetchCallback<T, Void> fetchCallback) {
        this.gridLoads.overtakeAll();
        Objects.requireNonNull(this.grid).setItems(fetchCallback);
    }

    protected void executeAsyncSearch(final String query, final Function<String, List<T>> searchFunction) {
        final var sb = Objects.requireNonNull(this.searchButton);
        sb.setEnabled(false);
        sb.setText("Searching...");

        this.searchLatestAsync(this.gridLoads, () -> searchFunction.apply(query),
                items -> Objects.requireNonNull(this.grid).setItems(items), () -> {
                    sb.setEnabled(true);
                    sb.setText(this.getSearchButtonText());
                });
    }
}

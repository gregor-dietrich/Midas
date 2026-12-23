package de.vptr.midas.gui.view;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import jakarta.annotation.Nullable;
import jakarta.inject.Inject;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.function.ValueProvider;
import com.vaadin.flow.router.Route;

import de.vptr.midas.gui.component.button.CreateButton;
import de.vptr.midas.gui.component.button.DeleteButton;
import de.vptr.midas.gui.component.button.EditButton;
import de.vptr.midas.gui.component.button.RefreshButton;
import de.vptr.midas.gui.component.dialog.AdminPaymentDialog;
import de.vptr.midas.gui.component.layout.DateFilterLayout;
import de.vptr.midas.gui.component.layout.IntegerFilterLayout;
import de.vptr.midas.gui.component.layout.SearchLayout;
import de.vptr.midas.gui.component.layout.UserFilterLayout;
import de.vptr.midas.gui.dto.AccountResponseDto;
import de.vptr.midas.gui.dto.PaymentDto;
import de.vptr.midas.gui.dto.PaymentResponseDto;
import de.vptr.midas.gui.service.AccountService;
import de.vptr.midas.gui.service.PaymentService;
import de.vptr.midas.gui.util.MidasErrorHandler;
import de.vptr.midas.gui.util.PaginationParamUtil;

/** Admin view for managing payments. */
@Route(value = "admin/payments", layout = AdminMainLayout.class)
public class AdminPaymentView extends AbstractAdminEntityView<PaymentResponseDto> {

    @Inject
    transient PaymentService paymentService;

    @Inject
    transient AccountService accountService;

    @Nullable
    private IntegerField limitField;

    @Nullable
    private AdminPaymentDialog paymentDialog;
    @Nullable
    private transient List<AccountResponseDto> availableAccounts;

    @Override
    protected void onBeforeEnterAuthenticated() {
        this.loadAccountsAsync();
        this.setupLazyDataProvider();
    }

    private void loadAccountsAsync() {
        this.loadDataAsync(() -> this.accountService.getAllAccounts(), accounts -> {
            this.availableAccounts = accounts;
        }, throwable -> {
            this.availableAccounts = List.of();
            MidasErrorHandler.handleInUiContext(throwable);
        }, 15);
    }

    @Override
    protected String getViewTitle() {
        return "Payments";
    }

    @Override
    protected Class<PaymentResponseDto> getEntityClass() {
        return PaymentResponseDto.class;
    }

    @Override
    protected String getEntityNameSingle() {
        return "Payment";
    }

    @Override
    protected String getSearchPlaceholder() {
        return "Search by comment or other account...";
    }

    @Override
    protected String getSearchButtonText() {
        return "Search Payments";
    }

    @Override
    protected void initAdditionalComponents() {
        this.paymentDialog =
                new AdminPaymentDialog(this.paymentService, this::setupLazyDataProvider, this.getAuthFailureRunnable());
        this.availableAccounts = List.of();
    }

    @Override
    protected void appendExtraFilters(final SearchLayout searchLayout, final DateFilterLayout dateFilterLayout,
            final UserFilterLayout userFilterLayout) {
        final var recentFilterLayout =
                new IntegerFilterLayout(ignore -> this.loadRecentPayments(), "Load Recent", "How many?", "100px");
        this.limitField = recentFilterLayout.getIntegerField();
        this.limitField.setMin(1);
        this.limitField.setMax(PaginationParamUtil.MAX_SIZE);
        this.limitField.setValue(10);

        searchLayout.add(recentFilterLayout, dateFilterLayout, userFilterLayout);
    }

    private void loadRecentPayments() {
        final int limit = Objects.requireNonNull(this.limitField).getValue() != null ? this.limitField.getValue() : 10;
        this.loadGridAsync(() -> this.paymentService.getRecentPayments(limit));
    }

    @Override
    protected void setupLazyDataProvider() {
        this.setLazyItems(query -> this.paymentService.getAllPayments(query.getPage(), query.getPageSize()).stream());
    }

    @Override
    protected void executeSearch() {
        final String query = Objects.requireNonNull(this.searchField).getValue();
        this.executeAsyncSearch(query, q -> this.paymentService.searchPayments(q.trim()));
    }

    @Override
    protected void executeDateRangeFilter(final LocalDate startDate, final LocalDate endDate) {
        this.loadGridAsync(() -> this.paymentService.getPaymentsByDateRange(startDate, endDate));
    }

    @Override
    protected void executeUserFilter(final String userPublicId) {
        this.loadGridAsync(() -> this.paymentService.getPaymentsByUser(userPublicId));
    }

    @Override
    protected HorizontalLayout createButtonLayout() {
        final var layout = new HorizontalLayout();
        layout.setSpacing(true);
        layout.add(new RefreshButton(ignore -> this.setupLazyDataProvider()),
                new CreateButton(
                        ignore -> Objects.requireNonNull(this.paymentDialog).open(null, this.availableAccounts),
                        "Create Payment"));
        return layout;
    }

    @Override
    protected void configureGrid(final Grid<PaymentResponseDto> g) {
        g.addColumn((ValueProvider<PaymentResponseDto, ?>) PaymentResponseDto::getPublicId).setHeader("ID")
                .setWidth("80px").setFlexGrow(0);
        g.addColumn((ValueProvider<PaymentResponseDto, ?>) PaymentResponseDto::getUsername).setHeader("User")
                .setWidth("100px").setFlexGrow(0);
        g.addColumn((ValueProvider<PaymentResponseDto, ?>) PaymentResponseDto::getSourceAccountName).setHeader("Sender")
                .setWidth("150px").setFlexGrow(0);
        g.addColumn((ValueProvider<PaymentResponseDto, ?>) PaymentResponseDto::getTargetAccountName)
                .setHeader("Recipient").setWidth("150px").setFlexGrow(0);
        g.addColumn(payment -> payment.getAmount() != null ? payment.getAmount().toString() : "").setHeader("Amount")
                .setWidth("120px").setFlexGrow(0);
        g.addColumn((ValueProvider<PaymentResponseDto, ?>) PaymentResponseDto::getDate).setHeader("Date")
                .setWidth("120px").setFlexGrow(0);
        g.addColumn((ValueProvider<PaymentResponseDto, ?>) PaymentResponseDto::getComment).setHeader("Comment")
                .setFlexGrow(1);
        g.addColumn((ValueProvider<PaymentResponseDto, ?>) PaymentResponseDto::getCreated).setHeader("Created")
                .setWidth("120px").setFlexGrow(0);

        g.addComponentColumn(this::createActionButtons).setHeader("Actions").setWidth("150px").setFlexGrow(0);
    }

    private HorizontalLayout createActionButtons(final PaymentResponseDto payment) {
        final var layout = new HorizontalLayout();
        layout.setSpacing(true);

        final var editButton = new EditButton(ignore -> Objects.requireNonNull(this.paymentDialog)
                .open(PaymentDto.from(payment), this.availableAccounts));
        final var deleteButton = new DeleteButton(ignore -> this.handleDeletion(
                () -> this.paymentService.deletePayment(Objects.requireNonNull(payment.getPublicId()))));

        layout.add(editButton, deleteButton);
        return layout;
    }
}

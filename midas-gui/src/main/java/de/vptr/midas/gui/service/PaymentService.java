package de.vptr.midas.gui.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import de.vptr.midas.gui.client.PaymentClient;
import de.vptr.midas.gui.client.PaymentClient.DeletePaymentRequest;
import de.vptr.midas.gui.client.PaymentClient.GetAllPaymentsRequest;
import de.vptr.midas.gui.client.PaymentClient.GetPaymentsByDateRangeRequest;
import de.vptr.midas.gui.client.PaymentClient.GetPaymentsByUserRequest;
import de.vptr.midas.gui.client.PaymentClient.GetRecentPaymentsRequest;
import de.vptr.midas.gui.client.PaymentClient.SearchPaymentsRequest;
import de.vptr.midas.gui.client.PaymentClient.UpdatePaymentRequest;
import de.vptr.midas.gui.dto.PaymentDto;
import de.vptr.midas.gui.dto.PaymentResponseDto;
import de.vptr.midas.gui.util.LogSanitizer;
import de.vptr.midas.gui.util.PaginationParamUtil;
import de.vptr.midas.gui.util.ServiceHelper;

/** Service for payment operations. */
@ApplicationScoped
public class PaymentService {

    private static final Logger LOG = Logger.getLogger(PaymentService.class);

    @Inject
    @RestClient
    PaymentClient paymentClient;

    @Inject
    AuthService authService;

    /** Returns the all payments. */
    public List<PaymentResponseDto> getAllPayments(final Integer page, final Integer size) {
        LOG.debug("Fetching all payments");
        final Integer safePage = PaginationParamUtil.sanitizePage(page);
        final Integer safeSize = PaginationParamUtil.sanitizeSize(size);
        return ServiceHelper.execute(
                () -> this.paymentClient
                        .getAllPayments(GetAllPaymentsRequest.newInstance().page(safePage).size(safeSize)),
                this.authService, LOG, "fetching payments");
    }

    /** Returns the payments by user. */
    public List<PaymentResponseDto> getPaymentsByUser(final String userId) {
        LOG.debugf("Fetching payments for user: %s", LogSanitizer.sanitize(userId));
        return ServiceHelper.execute(
                () -> this.paymentClient.getPaymentsByUser(GetPaymentsByUserRequest.newInstance().userPublicId(userId)),
                this.authService, LOG, "fetching payments for user " + userId);
    }

    /** Returns the recent payments. */
    public List<PaymentResponseDto> getRecentPayments(final int limit) {
        final int safeLimit = PaginationParamUtil.sanitizeRecentLimit(limit);
        LOG.debugf("Fetching recent payments with limit: %s", safeLimit);
        return ServiceHelper.execute(
                () -> this.paymentClient.getRecentPayments(GetRecentPaymentsRequest.newInstance().limit(safeLimit)),
                this.authService, LOG, "fetching recent payments");
    }

    /** Returns the payments by date range. */
    public List<PaymentResponseDto> getPaymentsByDateRange(final LocalDate startDate, final LocalDate endDate) {
        LOG.debugf("Fetching payments for date range: %s to %s", LogSanitizer.sanitize(startDate),
                LogSanitizer.sanitize(endDate));
        return ServiceHelper.execute(
                () -> this.paymentClient.getPaymentsByDateRange(
                        GetPaymentsByDateRangeRequest.newInstance().startDate(startDate).endDate(endDate)),
                this.authService, LOG, "fetching payments by date range");
    }

    /** Creates a new payment. */
    public PaymentDto createPayment(final PaymentDto payment) {
        LOG.debugf("Creating new payment: %s", LogSanitizer.sanitize(payment));
        return PaymentDto.from(ServiceHelper.execute(() -> this.paymentClient.createPayment(payment), this.authService,
                LOG, "creating payment", "Failed to create payment"));
    }

    /** Updates the payment. */
    public PaymentDto updatePayment(final PaymentDto payment) {
        LOG.debugf("Updating payment: %s", LogSanitizer.sanitize(payment));
        final var paymentId = Objects.requireNonNull(payment.getPublicId(), "Payment ID must not be null for update");
        return PaymentDto.from(ServiceHelper.execute(
                () -> this.paymentClient.updatePayment(UpdatePaymentRequest.newInstance().publicId(paymentId), payment),
                this.authService, LOG, "updating payment " + payment.getPublicId(), "Failed to update payment"));
    }

    /** Handles the delete payment operation. */
    public void deletePayment(final String id) {
        LOG.debugf("Deleting payment with ID: %s", LogSanitizer.sanitize(id));
        ServiceHelper.executeVoid(
                () -> this.paymentClient.deletePayment(DeletePaymentRequest.newInstance().publicId(id)),
                this.authService, LOG, "deleting payment " + id);
    }

    /** Handles the search payments operation. */
    public List<PaymentResponseDto> searchPayments(final String query) {
        LOG.debugf("Searching payments with query: %s", LogSanitizer.sanitize(query));
        return ServiceHelper.execute(
                () -> this.paymentClient.searchPayments(SearchPaymentsRequest.newInstance().query(query)),
                this.authService, LOG, "searching payments");
    }
}

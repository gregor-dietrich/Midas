package de.vptr.midas.gui.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import de.vptr.midas.gui.client.BackendHealthClient;
import de.vptr.midas.gui.util.LogSanitizer;

/** Service for checking backend availability. */
@ApplicationScoped
public class BackendAvailabilityService {

    private static final Logger LOG = Logger.getLogger(BackendAvailabilityService.class);

    @Inject
    @RestClient
    BackendHealthClient backendHealthClient;

    /**
     * Returns whether the backend is available, without SmallRye Fault Tolerance decorators.
     *
     * <p>
     * Safe for use from non-Quarkus threads (e.g. ForkJoinPool) where timeout and retry interceptors fail due to
     * missing config context.
     */
    public boolean isBackendAvailable() {
        LOG.trace("Checking backend availability");
        try (var response = this.backendHealthClient.checkHealth()) {
            final var available = response.getStatus() == 200;
            if (!available) {
                LOG.warnf("Backend returned non-200 status: %s", response.getStatus());
            }
            return available;
        } catch (final RuntimeException e) {
            LOG.debugf("Health check failed: %s", LogSanitizer.sanitize(e.getMessage()));
            return false;
        }
    }
}

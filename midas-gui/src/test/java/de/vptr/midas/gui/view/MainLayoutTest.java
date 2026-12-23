package de.vptr.midas.gui.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.router.QueryParameters;

import de.vptr.midas.gui.exception.AuthenticationException;

@ExtendWith(MockitoExtension.class)
class MainLayoutTest extends AbstractMainLayoutTestBase {

    @InjectMocks
    MainLayout mainLayout;

    @Override
    protected AbstractMainLayoutBase getLayout() {
        return this.mainLayout;
    }

    @ParameterizedTest
    @ValueSource(classes = { BackendErrorView.class, LoginView.class })
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void beforeEnter_shouldSkipAuthCheck_whenTargetIsPublic(final Class<?> target) {
        when(this.event.getNavigationTarget()).thenReturn((Class) target);

        this.mainLayout.beforeEnter(this.event);

        verify(this.authService, never()).isAuthenticated();
        verify(this.event, never()).forwardTo(eq(LoginView.class), any(QueryParameters.class));
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void beforeEnter_shouldForwardToLogin_whenNotAuthenticated() {
        when(this.event.getNavigationTarget()).thenReturn((Class) HomeView.class);
        when(this.authService.isAuthenticated()).thenReturn(false);

        this.mainLayout.beforeEnter(this.event);

        verify(this.event).forwardTo(LoginView.class, QueryParameters.empty());
    }

    /** Checking the session clears the name of a user whose stored credentials have expired. */
    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void beforeEnter_shouldExplainTheSignOut_whenTheStoredCredentialsHaveExpired() {
        final var username = new AtomicReference<>("member");
        when(this.event.getNavigationTarget()).thenReturn((Class) HomeView.class);
        when(this.authService.getUsername()).thenAnswer(ignore -> username.get());
        when(this.authService.isAuthenticated()).thenAnswer(ignore -> {
            username.set(null);
            return false;
        });

        this.mainLayout.beforeEnter(this.event);

        verify(this.event).forwardTo(LoginView.class, LoginView.EXPIRED);
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void beforeEnter_shouldNotForward_whenAuthenticated() {
        when(this.event.getNavigationTarget()).thenReturn((Class) HomeView.class);
        when(this.authService.isAuthenticated()).thenReturn(true);

        this.mainLayout.beforeEnter(this.event);

        verify(this.event, never()).forwardTo(eq(LoginView.class), any(QueryParameters.class));
        verify(this.event, never()).forwardTo(anyString());
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void beforeEnter_shouldNotBuildTheLayout_whenSignedOut() {
        this.mainLayout.initialized = false;
        when(this.event.getNavigationTarget()).thenReturn((Class) HomeView.class);

        this.mainLayout.beforeEnter(this.event);

        verify(this.event).forwardTo(LoginView.class, QueryParameters.empty());
        assertThat(this.mainLayout.initialized).isFalse();
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void beforeEnter_shouldExplainTheSignOut_whenTheRankLookupFindsTheSessionExpired() {
        this.mainLayout.rightSide = new HorizontalLayout();
        when(this.event.getNavigationTarget()).thenReturn((Class) HomeView.class);
        when(this.authService.isAuthenticated()).thenReturn(true);
        when(this.userRankService.getCurrentUserRank()).thenThrow(new AuthenticationException("Session expired"));

        this.mainLayout.beforeEnter(this.event);

        verify(this.event).forwardTo(LoginView.class, LoginView.EXPIRED);
    }
}

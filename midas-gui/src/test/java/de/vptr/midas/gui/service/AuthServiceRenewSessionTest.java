package de.vptr.midas.gui.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import com.vaadin.flow.component.PushConfiguration;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.internal.CurrentInstance;
import com.vaadin.flow.server.Command;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinResponse;
import com.vaadin.flow.server.VaadinServletRequest;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.VaadinSessionState;
import com.vaadin.flow.server.WrappedSession;
import com.vaadin.flow.shared.communication.PushMode;

import de.vptr.midas.gui.util.AbstractSessionServiceTestBase;

/** Pins how {@link AuthService#renewSession()} prepares a session for a sign-in. */
class AuthServiceRenewSessionTest extends AbstractSessionServiceTestBase {

    private static final String TICKET_ATTRIBUTE = "sign-in.ticket";

    /** Held here because CurrentInstance keeps only a weak reference to it. */
    @Mock
    VaadinServletRequest request;

    /** Held here for the same reason. */
    @Mock
    VaadinResponse response;

    /** The page with the click, held here for the same reason. */
    @Mock
    UI currentUi;

    @Mock
    PushConfiguration push;

    /** Stands for the old servlet session and for the new one. */
    @Mock
    WrappedSession servletSession;

    @InjectMocks
    AuthService authService;

    @BeforeEach
    void openPage() {
        lenient().when(this.vaadinSession.getState()).thenReturn(VaadinSessionState.OPEN);
        lenient().when(this.currentUi.getPushConfiguration()).thenReturn(this.push);
        UI.setCurrent(this.currentUi);
    }

    @AfterEach
    void clearCurrentInstances() {
        CurrentInstance.clearAll();
    }

    private void startRequest() {
        lenient().when(this.request.getWrappedSession()).thenReturn(this.servletSession);
        CurrentInstance.set(VaadinRequest.class, this.request);
        CurrentInstance.set(VaadinResponse.class, this.response);
    }

    private void verifySessionUntouched() {
        verify(this.vaadinSession, never()).setAttribute(anyString(), any());
        verify(this.vaadinSession, never()).close();
    }

    @Test
    void renewSession_shouldEndTheServletSession_andStoreTheTicketUnderTheSessionLock() {
        this.startRequest();

        final String ticket = this.authService.renewSession();

        final var order = inOrder(this.vaadinSession, this.servletSession);
        order.verify(this.vaadinSession).lock();
        order.verify(this.servletSession).invalidate();
        final ArgumentCaptor<Object> stored = ArgumentCaptor.captor();
        order.verify(this.vaadinSession).setAttribute(eq(TICKET_ATTRIBUTE), stored.capture());
        order.verify(this.vaadinSession).unlock();
        assertThat(ticket.equals(stored.getValue())).as("stored ticket is the returned one").isTrue();
    }

    /** Closing the push connection has to come first: it belongs to the servlet session that ends. */
    @Test
    void renewSession_shouldSwitchPushOff_beforeTheServletSessionEnds() {
        this.startRequest();

        this.authService.renewSession();

        final var order = inOrder(this.push, this.servletSession);
        order.verify(this.push).setPushMode(PushMode.DISABLED);
        order.verify(this.servletSession).invalidate();
    }

    @Test
    void renewSession_shouldIssueAnotherTicketEachTime() {
        this.startRequest();

        assertThat(this.authService.renewSession().equals(this.authService.renewSession())).isFalse();
    }

    @Test
    void renewSession_shouldCloseEveryPageButTheCurrentOne() {
        this.startRequest();
        final List<UI> others = List.of(mock(UI.class), mock(UI.class));
        for (final UI other : others) {
            doAnswer(call -> {
                call.getArgument(0, Command.class).execute();
                return null;
            }).when(other).accessSynchronously(any());
        }
        when(this.vaadinSession.getUIs()).thenReturn(List.of(others.get(0), this.currentUi, others.get(1)));

        this.authService.renewSession();

        assertThat(others).allSatisfy(other -> verify(other).close());
        verify(this.currentUi, never()).accessSynchronously(any());
        verify(this.currentUi, never()).close();
    }

    @Test
    void renewSession_shouldThrow_andChangeNothing_withoutRequest() {
        CurrentInstance.set(VaadinResponse.class, this.response);

        assertThatIllegalStateException().isThrownBy(() -> this.authService.renewSession());

        verifyNoInteractions(this.vaadinSession);
    }

    /** A click that arrives over a WebSocket has a request, but no response to carry the new cookie. */
    @Test
    void renewSession_shouldThrow_andChangeNothing_withoutResponse() {
        CurrentInstance.set(VaadinRequest.class, this.request);

        assertThatIllegalStateException().isThrownBy(() -> this.authService.renewSession());

        verifyNoInteractions(this.request, this.vaadinSession);
    }

    @Test
    void renewSession_shouldThrow_andChangeNothing_whenTheSessionHasEnded() {
        this.startRequest();
        when(this.vaadinSession.getState()).thenReturn(VaadinSessionState.CLOSING);

        assertThatIllegalStateException().isThrownBy(() -> this.authService.renewSession());

        verifyNoInteractions(this.request, this.push);
        this.verifySessionUntouched();
    }

    @Test
    void renewSession_shouldReplaceTheTicket_evenIfPagesFailToClose() {
        this.startRequest();
        final UI other = mock(UI.class);
        doThrow(new IllegalStateException("push failed")).when(other).accessSynchronously(any());
        when(this.vaadinSession.getUIs()).thenReturn(List.of(other));

        assertThatIllegalStateException().isThrownBy(() -> this.authService.renewSession());

        verify(this.vaadinSession).setAttribute(eq(TICKET_ATTRIBUTE), any());
    }

    @Test
    void renewSession_shouldThrow_andChangeNothing_withoutSession() {
        this.startRequest();
        this.vaadinSessionMock.when(VaadinSession::getCurrent).thenReturn(null);

        assertThatIllegalStateException().isThrownBy(() -> this.authService.renewSession());

        verifyNoInteractions(this.request);
    }

    @Test
    void renewSession_shouldThrow_andChangeNothing_withoutPage() {
        this.startRequest();
        UI.setCurrent(null);

        assertThatIllegalStateException().isThrownBy(() -> this.authService.renewSession());

        verifyNoInteractions(this.request, this.vaadinSession);
    }

    @Test
    void renewSession_shouldIssueNoTicket_whenTheServletSessionHasEnded() {
        this.startRequest();
        doThrow(new IllegalStateException("no session")).when(this.servletSession).invalidate();

        assertThatIllegalStateException().isThrownBy(() -> this.authService.renewSession());

        this.verifySessionUntouched();
        verify(this.vaadinSession).unlock();
    }
}

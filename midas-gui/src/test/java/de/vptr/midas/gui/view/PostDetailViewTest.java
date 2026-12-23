package de.vptr.midas.gui.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.dom.ElementFactory;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.server.Command;
import com.vaadin.flow.shared.Registration;

import de.vptr.midas.gui.dto.PostCommentResponseDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.Broadcaster;
import de.vptr.midas.gui.service.PostCommentService;
import de.vptr.midas.gui.util.NotificationUtil;

@SuppressWarnings({ "PMD.AvoidAccessibilityAlteration", "PMD.AvoidThrowingRawExceptionTypes", "StringConcatToTextBlock",
        "UnnecessaryAssignment" })
class PostDetailViewTest {

    private MockedStatic<UI> uiMock;
    private MockedStatic<NotificationUtil> notificationMock;
    private UI ui;
    private PostDetailView view;
    private Broadcaster broadcaster;
    private PostCommentService postCommentService;

    @BeforeEach
    void setUp() throws Exception {
        this.ui = mock(UI.class);
        this.uiMock = mockStatic(UI.class);
        this.uiMock.when(UI::getCurrent).thenReturn(this.ui);
        this.notificationMock = mockStatic(NotificationUtil.class);
        this.broadcaster = mock(Broadcaster.class);
        this.postCommentService = mock(PostCommentService.class);
        this.view = new PostDetailView();
        this.view.broadcaster = this.broadcaster;
        this.view.postCommentService = this.postCommentService;

        // Manually trigger component internal state to allow getUI() to work
        final var getElementMethod = Component.class.getDeclaredMethod("getElement");
        getElementMethod.setAccessible(true);
        final var element = ElementFactory.createDiv();
        final var field = Component.class.getDeclaredField("element");
        field.setAccessible(true);
        field.set(this.view, element);

        // Mock getUI() on the component
        this.view = Mockito.spy(this.view);
        Mockito.doReturn(Optional.of(this.ui)).when(this.view).getUI();
    }

    @AfterEach
    void tearDown() {
        this.uiMock.close();
        this.notificationMock.close();
    }

    @Test
    void onAttach_shouldRegisterBroadcaster() {
        final var registration = mock(Registration.class);
        when(this.broadcaster.register(any())).thenReturn(registration);

        this.view.onAttach(new AttachEvent(this.view, true));

        verify(this.broadcaster).register(any());
    }

    @Test
    void onDetach_shouldUnregisterBroadcaster() {
        final var registration = mock(Registration.class);
        when(this.broadcaster.register(any())).thenReturn(registration);

        this.view.onAttach(new AttachEvent(this.view, true));

        this.view.onDetach(new DetachEvent(this.view));

        verify(registration).remove();
    }

    @SuppressWarnings("unchecked")
    private Consumer<String> attachToPost(final String postId) {
        final ArgumentCaptor<Consumer<String>> captor = ArgumentCaptor.forClass(Consumer.class);
        when(this.broadcaster.register(captor.capture())).thenReturn(mock(Registration.class));

        try {
            final var field = PostDetailView.class.getDeclaredField("currentPostId");
            field.setAccessible(true);
            field.set(this.view, postId);
        } catch (final Exception e) {
            throw new RuntimeException(e);
        }

        this.view.onAttach(new AttachEvent(this.view, true));

        // Mock UI.access to run immediately
        when(this.ui.access(any(Command.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Command.class).execute();
            // UI.access returns a Registration that might be cast to Future.
            return mock(Registration.class, Mockito.withSettings().extraInterfaces(Future.class));
        });

        return captor.getValue();
    }

    private VerticalLayout commentsContainer() throws ReflectiveOperationException {
        final var field = PostDetailView.class.getDeclaredField("commentsContainer");
        field.setAccessible(true);
        return (VerticalLayout) field.get(this.view);
    }

    private String commentsHeading() throws ReflectiveOperationException {
        return ((H3) this.commentsContainer().getComponentAt(0)).getText();
    }

    @Test
    void broadcasterCallback_shouldRefreshComments_whenMessageMatchesCurrentPost() {
        this.attachToPost("123").accept("comment-created:123");

        verify(this.postCommentService, timeout(5_000)).getCommentsByPost("123");
    }

    @Test
    @SuppressWarnings("unchecked")
    void overlappingCommentLoads_shouldOnlyShowNewerResults() throws Exception {
        final ArgumentCaptor<Consumer<List<PostCommentResponseDto>>> loaded = ArgumentCaptor.forClass(Consumer.class);
        final ArgumentCaptor<Consumer<Throwable>> failed = ArgumentCaptor.forClass(Consumer.class);
        Mockito.doNothing().when(this.view).loadDataAsync(any(), loaded.capture(), failed.capture(), anyInt());
        final var callback = this.attachToPost("123");
        for (int i = 0; i < 3; i++) {
            callback.accept("comment-created:123");
        }
        final var comment = new PostCommentResponseDto();

        loaded.getAllValues().get(1).accept(List.of(comment));
        loaded.getAllValues().get(0).accept(List.of());
        failed.getAllValues().get(0).accept(new ServiceException("Backend request failed"));

        assertThat(this.commentsHeading()).isEqualTo("Comments (1)");
        this.notificationMock.verifyNoInteractions();

        loaded.getAllValues().get(2).accept(List.of(comment, comment));

        assertThat(this.commentsHeading()).isEqualTo("Comments (2)");

        this.view.handleCommentLoadError(new ServiceException("Backend request failed"));

        assertThat(this.commentsHeading()).isEqualTo("Comments (2)");
    }

    @Test
    void handleCommentLoadError_shouldSayTheCommentsAreMissing_whenNoneAreShown() throws Exception {
        this.view.handleCommentLoadError(new ServiceException("Backend request failed"));

        assertThat(this.commentsContainer().getChildren()).singleElement()
                .satisfies(child -> assertThat(((Span) child).getText()).isEqualTo("Comments could not be loaded."));
    }

    @Test
    void onBeforeEnter_shouldDropThePreviousPostsComments() throws Exception {
        this.view.handleCommentLoadError(new ServiceException("Backend request failed"));
        this.view.identifier = "Next post";
        Mockito.doNothing().when(this.view).loadDataAsync(any(), any(), any(), anyInt());

        this.view.onBeforeEnterAuthenticated(mock(BeforeEnterEvent.class));

        assertThat(this.commentsContainer().getComponentCount()).isZero();
    }

    @Test
    void handleCommentLoadError_shouldNavigateToLogin_whenAuthenticationFails() {
        this.view.handleCommentLoadError(new AuthenticationException("Session expired"));

        this.notificationMock.verify(() -> NotificationUtil.showError("Session expired. Please log in again."));
        verify(this.ui).navigate(LoginView.class);
    }
}

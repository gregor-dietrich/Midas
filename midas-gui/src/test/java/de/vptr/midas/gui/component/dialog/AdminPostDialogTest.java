package de.vptr.midas.gui.component.dialog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.service.PostService;
import de.vptr.midas.gui.service.UserService;

@ExtendWith(MockitoExtension.class)
class AdminPostDialogTest extends AbstractDialogTest {

    @Mock
    PostService postService;

    @Mock
    UserService userService;

    @Test
    void open_shouldLeaveAnExpiredSessionToTheErrorHandler() {
        when(this.userService.getCurrentUser()).thenThrow(new AuthenticationException("Session expired"));

        final var dialog = new AdminPostDialog(this.postService, this.userService, this.onSave, this.onAuthFailure);

        assertThatExceptionOfType(AuthenticationException.class).isThrownBy(() -> dialog.open(null, List.of()));
        assertThat(dialog.isOpened()).isFalse();
        this.notificationMock.verifyNoInteractions();
    }
}

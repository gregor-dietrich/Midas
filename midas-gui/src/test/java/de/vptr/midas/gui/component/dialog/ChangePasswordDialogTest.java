package de.vptr.midas.gui.component.dialog;

import static de.vptr.midas.gui.util.UiTestUtil.findComponents;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.dom.Element;

import de.vptr.midas.gui.dto.PasswordChangeDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.NotificationUtil;

@ExtendWith(MockitoExtension.class)
class ChangePasswordDialogTest extends AbstractDialogTest {

    @Mock
    UserService userService;

    @Test
    void save_shouldRunOnAuthFailure_whenSessionHasExpired() {
        final var dialog = new ChangePasswordDialog(this.userService, this.onAuthFailure);
        doThrow(new AuthenticationException("Session expired")).when(this.userService)
                .changePassword(any(PasswordChangeDto.class));

        findComponents(dialog, PasswordField.class).forEach(field -> field.setValue("Secret123!"));
        findFooterButton(dialog.getElement(), "Change Password").click();

        this.notificationMock.verify(() -> NotificationUtil.showError("Session expired. Please log in again."));
        verify(this.onAuthFailure).run();
    }

    /** A dialog's footer is not among its child components, only in its element tree. */
    private static Button findFooterButton(final Element root, final String text) {
        return descendants(root).map(Element::getComponent).flatMap(Optional::stream)
                .filter(component -> component instanceof final Button button && text.equals(button.getText()))
                .map(Button.class::cast).findFirst().orElseThrow();
    }

    private static Stream<Element> descendants(final Element root) {
        return root.getChildren().flatMap(child -> Stream.concat(Stream.of(child), descendants(child)));
    }
}

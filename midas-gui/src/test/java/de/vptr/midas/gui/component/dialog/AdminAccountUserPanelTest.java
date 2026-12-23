package de.vptr.midas.gui.component.dialog;

import static de.vptr.midas.gui.util.UiTestUtil.findComponents;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.data.provider.DataProvider;
import com.vaadin.flow.data.provider.Query;

import de.vptr.midas.gui.dto.UserResponseDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.service.AccountService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.MockDataUtil;

@ExtendWith(MockitoExtension.class)
class AdminAccountUserPanelTest extends AbstractDialogTest {

    @Mock
    AccountService accountService;

    @Mock
    UserService userService;

    @Test
    @SuppressWarnings("unchecked")
    void availableUsers_shouldLeaveAnExpiredSessionToTheErrorHandler() {
        when(this.userService.getAllUsers(anyInt(), anyInt()))
                .thenThrow(new AuthenticationException("Session expired"));
        final var panel = new AdminAccountUserPanel(this.accountService, this.userService);
        panel.open(MockDataUtil.createAccountResponseDto(1L, "Savings"));

        final var provider =
                (DataProvider<UserResponseDto, String>) findComponents(panel, ComboBox.class).get(0).getDataProvider();

        assertThatExceptionOfType(AuthenticationException.class).isThrownBy(() -> provider.fetch(new Query<>()));
        this.notificationMock.verifyNoInteractions();
    }
}

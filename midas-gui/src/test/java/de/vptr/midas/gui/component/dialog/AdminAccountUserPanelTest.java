package de.vptr.midas.gui.component.dialog;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import de.vptr.midas.gui.service.AccountService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.MockDataUtil;
import de.vptr.midas.gui.util.NotificationUtil;

@ExtendWith(MockitoExtension.class)
class AdminAccountUserPanelTest extends AbstractDialogTest {

    @Mock
    AccountService accountService;

    @Mock
    UserService userService;

    @Test
    void addUser_shouldRefuseAnExistingUser_andAddAnother() {
        final var member = MockDataUtil.createUserResponseDto("u1", "anna", "anna@example.org");
        final var other = MockDataUtil.createUserResponseDto("u2", "ben", "ben@example.org");
        when(this.accountService.getAssociatedUsers("1")).thenReturn(List.of(member));
        when(this.userService.getAllUsers(anyInt(), anyInt())).thenReturn(List.of(member, other));
        final var panel = new AdminAccountUserPanel(this.accountService, this.userService);
        panel.open(MockDataUtil.createAccountResponseDto(1L, "Savings"));

        addOfferedUser(panel, member);

        this.notificationMock
                .verify(() -> NotificationUtil.showWarning("User is already associated with this account"));
        verify(this.accountService, never()).associateUserWithAccount(anyString(), anyString());

        addOfferedUser(panel, other);

        verify(this.accountService).associateUserWithAccount("1", "u2");
    }
}

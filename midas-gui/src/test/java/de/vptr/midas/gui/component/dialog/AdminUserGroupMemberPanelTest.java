package de.vptr.midas.gui.component.dialog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import de.vptr.midas.gui.dto.UserGroupResponseDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.service.UserGroupService;
import de.vptr.midas.gui.service.UserService;

@ExtendWith(MockitoExtension.class)
class AdminUserGroupMemberPanelTest extends AbstractDialogTest {

    @Mock
    UserGroupService groupService;

    @Mock
    UserService userService;

    @Test
    void open_shouldLeaveAnExpiredSessionToTheErrorHandler_whileListingMembers() {
        when(this.groupService.getUsersInGroup("g1")).thenThrow(new AuthenticationException("Session expired"));

        this.assertThatOpenFails();
        verifyNoInteractions(this.userService);
    }

    @Test
    void open_shouldLeaveAnExpiredSessionToTheErrorHandler_whileListingAvailableUsers() {
        when(this.userService.getAllUsers(anyInt(), anyInt()))
                .thenThrow(new AuthenticationException("Session expired"));

        this.assertThatOpenFails();
    }

    private void assertThatOpenFails() {
        final var panel = new AdminUserGroupMemberPanel(this.groupService, this.userService);

        assertThatExceptionOfType(AuthenticationException.class)
                .isThrownBy(() -> panel.open(new UserGroupResponseDto().publicId("g1").name("Staff")));
        assertThat(panel.isOpened()).isFalse();
        this.notificationMock.verifyNoInteractions();
    }
}

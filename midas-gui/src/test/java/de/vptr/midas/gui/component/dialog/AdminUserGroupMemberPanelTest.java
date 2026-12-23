package de.vptr.midas.gui.component.dialog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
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

import de.vptr.midas.gui.dto.UserDto;
import de.vptr.midas.gui.dto.UserGroupResponseDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.service.UserGroupService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.MockDataUtil;
import de.vptr.midas.gui.util.NotificationUtil;

@ExtendWith(MockitoExtension.class)
class AdminUserGroupMemberPanelTest extends AbstractDialogTest {

    @Mock
    UserGroupService groupService;

    @Mock
    UserService userService;

    @Test
    void addUser_shouldRefuseAnExistingUser_andAddAnother() {
        final var member = MockDataUtil.createUserResponseDto("u1", "anna", "anna@example.org");
        final var other = MockDataUtil.createUserResponseDto("u2", "ben", "ben@example.org");
        final var membership = new UserDto();
        membership.setPublicId("u1");
        when(this.groupService.getUsersInGroup("g1")).thenReturn(List.of(membership));
        when(this.userService.getAllUsers(anyInt(), anyInt())).thenReturn(List.of(member, other));
        final var panel = new AdminUserGroupMemberPanel(this.groupService, this.userService);
        panel.open(new UserGroupResponseDto().publicId("g1").name("Staff"));

        addOfferedUser(panel, member);

        this.notificationMock.verify(() -> NotificationUtil.showWarning("User is already a member of this group"));
        verify(this.groupService, never()).addUserToGroup(anyString(), anyString());

        addOfferedUser(panel, other);

        verify(this.groupService).addUserToGroup("g1", "u2");
    }

    @Test
    void open_shouldLeaveAnExpiredSessionToTheErrorHandler() {
        when(this.groupService.getUsersInGroup("g1")).thenThrow(new AuthenticationException("Session expired"));
        final var panel = new AdminUserGroupMemberPanel(this.groupService, this.userService);

        assertThatExceptionOfType(AuthenticationException.class)
                .isThrownBy(() -> panel.open(new UserGroupResponseDto().publicId("g1").name("Staff")));
        assertThat(panel.isOpened()).isFalse();
        this.notificationMock.verifyNoInteractions();
    }
}

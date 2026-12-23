package de.vptr.midas.gui.component.dialog;

import static de.vptr.midas.gui.util.UiTestUtil.findButton;
import static de.vptr.midas.gui.util.UiTestUtil.findComponent;
import static de.vptr.midas.gui.util.UiTestUtil.findComponents;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.QueryParameters;

import de.vptr.midas.gui.dto.UserDto;
import de.vptr.midas.gui.dto.UserRankResponseDto;
import de.vptr.midas.gui.dto.UserResponseDto;
import de.vptr.midas.gui.service.AuthService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.MockDataUtil;
import de.vptr.midas.gui.util.NotificationUtil;
import de.vptr.midas.gui.view.LoginView;

@ExtendWith(MockitoExtension.class)
class AdminUserDialogTest extends AbstractDialogTest {

    @Mock
    UserService userService;

    @Mock
    AuthService authService;

    /** As the API: only ASCII letters, digits, '.', '_' and '-'. */
    @ParameterizedTest
    @ValueSource(strings = { "colon:user", "größe", "trailing ", "blank\u3164name" }) // U+3164: Hangul filler
    void saveUser_shouldRejectForbiddenCharactersInUsername(final String username) {
        final var dialog = this.createDialog();

        this.fillAndSaveNewUser(dialog, username);

        final var usernameField = findUsernameField(dialog);
        assertThat(usernameField.isInvalid()).isTrue();
        assertThat(usernameField.getErrorMessage())
                .isEqualTo("Username may contain only the letters a-z, digits, '.', '_' and '-'");
        verify(this.userService, never()).createUser(any(UserDto.class));
    }

    /** A full update from an old grid row would undo what another administrator changed in the meantime. */
    @Test
    void saveUser_shouldSendOnlyTheChangedFieldAndTheId_onEdit() {
        final var dialog = this.openExistingUser();

        findEmailField(dialog).setValue("changed@example.com");
        findButton(dialog, "Save").click();

        assertThat(this.sentUpdate()).usingRecursiveComparison().isEqualTo(changesOf("changed@example.com"));
        verify(this.onSave).run();
    }

    @Test
    void saveUser_shouldSendEveryOtherChangedField_onEdit() {
        final var dialog = this.openExistingUser();

        findUsernameField(dialog).setValue("renamed");
        this.findRankComboBox(dialog).setValue(this.createRank("2", "User"));
        findCheckbox(dialog, "Activated").setValue(false);
        findCheckbox(dialog, "Banned").setValue(true);
        findButton(dialog, "Save").click();

        final var expected = new UserDto();
        expected.setPublicId("1");
        expected.setUsername("renamed");
        expected.setRankPublicId("2");
        expected.setActivated(false);
        expected.setBanned(true);
        assertThat(this.sentUpdate()).usingRecursiveComparison().isEqualTo(expected);
    }

    /** null means unchanged to the API, which clears the email on an empty string. */
    @Test
    void saveUser_shouldSendEmptyString_whenEmailIsCleared() {
        final var dialog = this.openExistingUser();

        findEmailField(dialog).clear();
        findButton(dialog, "Save").click();

        assertThat(this.sentUpdate()).usingRecursiveComparison().isEqualTo(changesOf(""));
    }

    @Test
    void saveUser_shouldAcceptAnApostropheInTheEmail() {
        final var dialog = this.openExistingUser();

        findEmailField(dialog).setValue("o'clock@example.com");
        findButton(dialog, "Save").click();

        assertThat(this.sentUpdate().getEmail()).isEqualTo("o'clock@example.com");
    }

    @Test
    void saveUser_shouldRejectAnEmailWithoutAt() {
        final var dialog = this.openExistingUser();

        findEmailField(dialog).setValue("nobody");
        findButton(dialog, "Save").click();

        assertThat(findEmailField(dialog).isInvalid()).isTrue();
        assertThat(findEmailField(dialog).getErrorMessage()).isEqualTo("Email must be valid or empty");
        verify(this.userService, never()).updateUser(any(UserDto.class));
    }

    /** The session keeps sending the old name, which the API no longer knows. */
    @Test
    void saveUser_shouldSignOut_whenOwnAccountIsRenamed() {
        this.signedInAs("existinguser");
        final var dialog = this.openExistingUser();
        when(this.userService.updateUser(any(UserDto.class)))
                .thenReturn(MockDataUtil.createUserResponseDto("1", "renamed", "existing@example.com"));

        findUsernameField(dialog).setValue("Renamed");
        final var loginUi = mock(UI.class);
        UI.setCurrent(loginUi);
        findButton(dialog, "Save").click();

        final var order = inOrder(this.authService, loginUi);
        order.verify(this.authService).logout();
        order.verify(loginUi).navigate(LoginView.class, QueryParameters.of(LoginView.RENAMED_PARAMETER, ""));
        verify(this.onSave, never()).run();
    }

    /** The API stores the name in lower case, so a change of case alone renames nobody. */
    @Test
    void saveUser_shouldStaySignedIn_whenOnlyTheCaseOfOwnNameChanges() {
        this.signedInAs("existinguser");
        final var dialog = this.openExistingUser();

        findUsernameField(dialog).setValue("ExistingUser");
        findButton(dialog, "Save").click();

        verify(this.authService, never()).logout();
        verify(this.onSave).run();
    }

    @Test
    void changePassword_shouldSendOnlyIdAndPassword_onAnotherUsersRow() throws ReflectiveOperationException {
        this.signedInAs("admin");
        final var dialog = this.openExistingUser();

        findButton(dialog, "Change Password").click();
        final var passwordDialog = passwordDialogOf(dialog);
        findComponents(passwordDialog, PasswordField.class).forEach(field -> field.setValue("Secret123!"));
        findButton(passwordDialog, "Change Password").click();

        final var expected = new UserDto();
        expected.setPublicId("1");
        expected.setPassword("Secret123!");
        assertThat(this.sentUpdate()).usingRecursiveComparison().isEqualTo(expected);
    }

    /** One's own password changes only with the current one, so one's own row opens the dialog that asks for it. */
    @Test
    void changePassword_shouldAskForCurrentPassword_onOwnRow() {
        final var dialog = this.createDialog();
        this.signedInAs("existinguser");

        dialog.open(createExistingUser(), List.of());
        try (var ownPasswordDialogs = mockConstruction(ChangePasswordDialog.class)) {
            findButton(dialog, "Change Password").click();

            assertThat(ownPasswordDialogs.constructed()).hasSize(1);
            verify(ownPasswordDialogs.constructed().get(0)).open();
        }
    }

    @Test
    void saveUser_shouldPreserveEnteredPassword_onCreate() {
        final var dialog = this.createDialog();
        when(this.userService.createUser(any(UserDto.class)))
                .thenReturn(MockDataUtil.createUserResponseDto("1", "newuser", "new@example.com"));

        this.fillAndSaveNewUser(dialog, "newuser");

        final ArgumentCaptor<UserDto> userCaptor = ArgumentCaptor.forClass(UserDto.class);
        verify(this.userService).createUser(userCaptor.capture());
        assertThat(userCaptor.getValue().getPassword()).isEqualTo("Secret123!");
        this.notificationMock.verify(() -> NotificationUtil.showSuccess("User created successfully"));
        verify(this.onSave).run();
    }

    @Test
    void openPasswordDialog_shouldUseMaskedPasswordFields() throws ReflectiveOperationException {
        final var dialog = this.createDialog();
        final var rank = this.createRank("1", "Administrator");

        dialog.open(createExistingUser(), List.of(rank));
        findButton(dialog, "Change Password").click();

        final List<PasswordField> passwordFields = findComponents(passwordDialogOf(dialog), PasswordField.class);
        assertThat(passwordFields).extracting(PasswordField::getLabel).containsExactlyInAnyOrder("New Password",
                "Confirm Password");
    }

    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private static FormDialog passwordDialogOf(final AdminUserDialog dialog) throws ReflectiveOperationException {
        final Field field = AdminUserDialog.class.getDeclaredField("passwordDialog");
        field.setAccessible(true);
        return (FormDialog) field.get(dialog);
    }

    /** The real comparison, against a session of this user. */
    private void signedInAs(final String username) {
        when(this.authService.getUsername()).thenReturn(username);
        when(this.authService.isCurrentUser(any())).thenCallRealMethod();
    }

    private static UserResponseDto createExistingUser() {
        return MockDataUtil.createUserResponseDto("1", "existinguser", "existing@example.com");
    }

    private AdminUserDialog openExistingUser() {
        final var user = createExistingUser();
        final var dialog = this.createDialog();
        lenient().when(this.userService.updateUser(any(UserDto.class))).thenReturn(user);
        dialog.open(user, List.of(this.createRank("1", "Administrator"), this.createRank("2", "User")));
        return dialog;
    }

    private UserDto sentUpdate() {
        final ArgumentCaptor<UserDto> userCaptor = ArgumentCaptor.forClass(UserDto.class);
        verify(this.userService).updateUser(userCaptor.capture());
        return userCaptor.getValue();
    }

    private static UserDto changesOf(final String email) {
        final var changes = new UserDto();
        changes.setPublicId("1");
        changes.setEmail(email);
        return changes;
    }

    private static TextField findUsernameField(final Component root) {
        return findComponent(root, TextField.class, field -> "Username".equals(field.getLabel()));
    }

    private static EmailField findEmailField(final Component root) {
        return findComponent(root, EmailField.class, field -> "Email".equals(field.getLabel()));
    }

    private static Checkbox findCheckbox(final Component root, final String label) {
        return findComponent(root, Checkbox.class, field -> label.equals(field.getLabel()));
    }

    private AdminUserDialog createDialog() {
        return new AdminUserDialog(this.userService, this.authService, this.onSave, this.onAuthFailure);
    }

    private void fillAndSaveNewUser(final AdminUserDialog dialog, final String username) {
        final var rank = this.createRank("1", "Administrator");
        dialog.open(null, List.of(rank));

        findUsernameField(dialog).setValue(username);
        findEmailField(dialog).setValue("new@example.com");
        findComponent(dialog, PasswordField.class, field -> "Password".equals(field.getLabel())).setValue("Secret123!");
        this.findRankComboBox(dialog).setValue(rank);

        findButton(dialog, "Save").click();
    }

    private UserRankResponseDto createRank(final String id, final String name) {
        final var rank = new UserRankResponseDto();
        rank.setPublicId(id);
        rank.setName(name);
        return rank;
    }

    @SuppressWarnings("unchecked")
    private ComboBox<UserRankResponseDto> findRankComboBox(final Component root) {
        return (ComboBox<UserRankResponseDto>) findComponent(root, ComboBox.class,
                field -> "Rank".equals(field.getLabel()));
    }

}

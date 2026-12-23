package de.vptr.midas.gui.component.dialog;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import jakarta.annotation.Nullable;

import org.jboss.logging.Logger;
import org.vaadin.lineawesome.LineAwesomeIcon;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.binder.ValidationException;
import com.vaadin.flow.data.validator.RegexpValidator;
import com.vaadin.flow.data.validator.StringLengthValidator;
import com.vaadin.flow.router.QueryParameters;

import de.vptr.midas.gui.dto.UserDto;
import de.vptr.midas.gui.dto.UserRankResponseDto;
import de.vptr.midas.gui.dto.UserResponseDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.AuthService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.NotificationUtil;
import de.vptr.midas.gui.view.LoginView;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Dialog for creating and editing users in the admin view. Encapsulates form fields, binder, password management, and
 * save/cancel logic.
 */
@SuppressFBWarnings(value = "EI_EXPOSE_REP2",
        justification = "Service reference intentionally stored for runtime behavior")
public class AdminUserDialog extends FormDialog {

    private static final Logger LOG = Logger.getLogger(AdminUserDialog.class);
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_LENGTH = 72;
    /** The API's username pattern (UserDto). The API also stores the name in lower case. */
    private static final String USERNAME_PATTERN = "^[a-zA-Z0-9._-]*$";
    /** The API's password pattern (UserDto): a digit, a lowercase and an uppercase letter, and a special character. */
    private static final Pattern PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[@#$%^&+=!]).*$");
    private static final String PASSWORD_RULES = "Password must be " + MIN_PASSWORD_LENGTH + "-" + MAX_PASSWORD_LENGTH
            + " characters with a digit, a lowercase and an uppercase letter, and one of @#$%^&+=!";

    private final transient UserService userService;
    private final transient AuthService authService;
    private final Runnable onSave;
    private final Runnable onAuthFailure;

    private final FormDialog passwordDialog;
    @Nullable
    private Binder<UserDto> binder;
    @Nullable
    private transient UserDto currentUser;
    @Nullable
    private transient UserResponseDto openedUser;

    /** Initializes AdminUserDialog. */
    public AdminUserDialog(final UserService userService, final AuthService authService, final Runnable onSave,
            final Runnable onAuthFailure) {
        super();
        this.userService = userService;
        this.authService = authService;
        this.onSave = onSave;
        this.onAuthFailure = onAuthFailure;
        this.passwordDialog = new FormDialog();
    }

    /** Opens the dialog. */
    public void open(@Nullable final UserResponseDto user, @Nullable final List<UserRankResponseDto> availableRanks) {
        this.removeAll();
        this.openedUser = user;
        this.currentUser = user != null ? UserDto.from(user) : new UserDto();
        final var b = new Binder<>(UserDto.class);
        this.binder = b;

        final var title = new H3(user != null ? "Edit User" : "Create User");

        final VerticalLayout titleLayout = new VerticalLayout();
        titleLayout.setPadding(false);
        titleLayout.setSpacing(false);
        titleLayout.add(title);

        final var form = new FormLayout();
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1));

        final var usernameField = new TextField("Username");
        usernameField.setRequired(true);
        usernameField.setMaxLength(50);
        usernameField.setInvalid(false);

        final var emailField = new EmailField("Email");
        emailField.setMaxLength(255);
        // The field's own pattern is narrower than the API's @Email, which has the last word
        emailField.setPattern("^\\S+@\\S+$");
        emailField.setI18n(new EmailField.EmailFieldI18n().setPatternErrorMessage("Email must be valid or empty"));

        form.add(usernameField, emailField);

        this.addPasswordControls(user, form, b);

        final var rankField = new ComboBox<UserRankResponseDto>("Rank");
        rankField.setItems(availableRanks != null ? availableRanks : List.of());
        rankField.setItemLabelGenerator(r -> r != null ? r.getName() : "");
        rankField.setRequired(true);
        rankField.setPlaceholder("Select a rank");
        rankField.setClearButtonVisible(false);
        rankField.setInvalid(false);

        final var activatedField = new Checkbox("Activated");
        final var bannedField = new Checkbox("Banned");

        form.add(rankField, activatedField, bannedField);

        bindUserFields(b, usernameField, emailField, rankField, activatedField, bannedField, availableRanks);

        final var buttonLayout = new HorizontalLayout();
        buttonLayout.setSpacing(true);

        final var saveButton = new Button("Save", e -> this.saveUser());
        saveButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        final var cancelButton = new Button("Cancel", e -> this.close());
        cancelButton.addThemeVariants(ButtonVariant.LUMO_TERTIARY);

        buttonLayout.add(saveButton, cancelButton);

        final var dialogLayout = new VerticalLayout(titleLayout, form, buttonLayout);
        dialogLayout.setSpacing(true);
        dialogLayout.setPadding(false);

        this.add(dialogLayout);
        b.readBean(this.currentUser);
        super.open();
    }

    private void addPasswordControls(@Nullable final UserResponseDto user, final FormLayout form,
            final Binder<UserDto> b) {
        if (user == null) {
            final var passwordField = new PasswordField("Password");
            passwordField.setRequired(true);
            passwordField.setMaxLength(MAX_PASSWORD_LENGTH);
            passwordField.setInvalid(false);
            form.add(passwordField);
            b.forField(passwordField).asRequired("Password is required")
                    .withValidator(this::isValidPassword, PASSWORD_RULES)
                    .bind(UserDto::getPassword, UserDto::setPassword);
            return;
        }

        final var passwordLayout = new VerticalLayout();
        passwordLayout.setPadding(false);
        passwordLayout.setMargin(false);
        passwordLayout.setSpacing(false);

        final var passwordLabel = new Span("Password");
        passwordLabel.getStyle().set("font-size", "var(--lumo-font-size-s)");
        passwordLabel.getStyle().set("font-weight", "500");
        passwordLabel.getStyle().set("color", "var(--lumo-secondary-text-color)");
        passwordLabel.getStyle().set("margin-bottom", "var(--lumo-space-xs)");

        final var passwordButton = new Button("Change Password");
        passwordButton.setPrefixComponent(LineAwesomeIcon.LOCK_SOLID.create());
        passwordButton.addClickListener(e -> {
            // The API changes one's own password only with the current one, which the other dialog asks for
            if (this.authService.isCurrentUser(user.getUsername())) {
                new ChangePasswordDialog(this.userService, this.onAuthFailure).open();
            } else {
                this.openPasswordDialog(user);
            }
        });

        passwordLayout.add(passwordLabel, passwordButton);
        form.add(passwordLayout);
    }

    private static void bindUserFields(final Binder<UserDto> b, final TextField usernameField,
            final EmailField emailField, final ComboBox<UserRankResponseDto> rankField, final Checkbox activatedField,
            final Checkbox bannedField, @Nullable final List<UserRankResponseDto> availableRanks) {
        b.forField(usernameField).asRequired("Username is required")
                .withValidator(new StringLengthValidator("Username must be between 3 and 50 characters", 3, 50))
                .withValidator(new RegexpValidator(
                        "Username may contain only the letters a-z, digits, '.', '_' and '-'", USERNAME_PATTERN))
                .bind(UserDto::getUsername, UserDto::setUsername);

        b.forField(emailField).bind(UserDto::getEmail, UserDto::setEmail);

        b.bind(activatedField, u -> Boolean.TRUE.equals(u.isActivated()), UserDto::setActivated);
        b.bind(bannedField, u -> Boolean.TRUE.equals(u.isBanned()), UserDto::setBanned);

        b.forField(rankField).asRequired("Rank is required").bind(
                u -> findRankByPublicId(availableRanks, u.getRankPublicId()),
                (u, value) -> u.setRankPublicId(value != null ? value.getPublicId() : null));
    }

    @Nullable
    private static UserRankResponseDto findRankByPublicId(@Nullable final List<UserRankResponseDto> availableRanks,
            @Nullable final String rankPublicId) {
        if (rankPublicId == null || availableRanks == null) {
            return null;
        }
        return availableRanks.stream().filter(rank -> Objects.equals(rank.getPublicId(), rankPublicId)).findFirst()
                .orElse(null);
    }

    private void openPasswordDialog(final UserResponseDto user) {
        this.passwordDialog.removeAll();

        final var title = new H3("Change Password for " + user.getUsername());

        final var form = new FormLayout();
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1));

        final var newPasswordField = new PasswordField("New Password");
        newPasswordField.setRequired(true);
        newPasswordField.setMaxLength(MAX_PASSWORD_LENGTH);
        newPasswordField.setInvalid(false);

        final var confirmPasswordField = new PasswordField("Confirm Password");
        confirmPasswordField.setRequired(true);
        confirmPasswordField.setMaxLength(MAX_PASSWORD_LENGTH);
        confirmPasswordField.setInvalid(false);

        form.add(newPasswordField, confirmPasswordField);

        final var buttonLayout = new HorizontalLayout();
        buttonLayout.setSpacing(true);

        final var saveButton = new Button("Change Password", e -> {
            final String newPassword = newPasswordField.getValue();
            final String confirmPassword = confirmPasswordField.getValue();

            if (newPassword == null || newPassword.trim().isEmpty()) {
                NotificationUtil.showError("Password is required");
                return;
            }

            if (!this.isValidPassword(newPassword)) {
                NotificationUtil.showError(PASSWORD_RULES);
                return;
            }

            if (!newPassword.equals(confirmPassword)) {
                NotificationUtil.showError("Passwords do not match");
                return;
            }

            this.changeUserPassword(user.getPublicId(), newPassword);
        });
        saveButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        final var cancelButton = new Button("Cancel", e -> this.passwordDialog.close());
        cancelButton.addThemeVariants(ButtonVariant.LUMO_TERTIARY);

        buttonLayout.add(saveButton, cancelButton);

        final var dialogLayout = new VerticalLayout(title, form, buttonLayout);
        dialogLayout.setSpacing(true);
        dialogLayout.setPadding(false);

        this.passwordDialog.add(dialogLayout);
        this.passwordDialog.open();
    }

    private void changeUserPassword(final String userId, final String newPassword) {
        try {
            final var passwordUpdateDto = new UserDto();
            passwordUpdateDto.setPublicId(userId);
            passwordUpdateDto.setPassword(newPassword);

            this.userService.updateUser(passwordUpdateDto);
            NotificationUtil.showSuccess("Password changed successfully");
            this.passwordDialog.close();

        } catch (final AuthenticationException e) {
            NotificationUtil.showError("Session expired. Please log in again.");
            this.onAuthFailure.run();
        } catch (final ServiceException e) {
            NotificationUtil.showError(e, "Changing password failed. Please try again.");
        } catch (final RuntimeException e) {
            LOG.error("Unexpected error changing password", e);
            NotificationUtil.showError("Unexpected error occurred");
        }
    }

    private void saveUser() {
        try {
            final var b = Objects.requireNonNull(this.binder);
            final var u = Objects.requireNonNull(this.currentUser);

            b.writeBean(u);

            if (u.getPublicId() == null) {
                this.userService.createUser(u);
                NotificationUtil.showSuccess("User created successfully");
            } else {
                final var original = Objects.requireNonNull(this.openedUser);
                final var updated = this.userService.updateUser(changes(original, u));
                // The session still sends the old name, so the next request would be refused as expired
                if (this.authService.isCurrentUser(original.getUsername())
                        && !Objects.equals(original.getUsername(), updated.getUsername())) {
                    this.close();
                    this.authService.logout();
                    // Ending the session reloads the page, which drops a notification, so the login page shows it
                    UI.getCurrentOrThrow().navigate(LoginView.class,
                            QueryParameters.of(LoginView.RENAMED_PARAMETER, ""));
                    return;
                }
                NotificationUtil.showSuccess("User updated successfully");
            }

            this.close();
            this.onSave.run();

        } catch (final ValidationException e) {
            NotificationUtil.showError("Please check the form for errors");
        } catch (final AuthenticationException e) {
            NotificationUtil.showError("Session expired. Please log in again.");
            this.onAuthFailure.run();
        } catch (final ServiceException e) {
            NotificationUtil.showError(e, "Saving user failed. Please try again.");
        } catch (final RuntimeException e) {
            LOG.error("Unexpected error saving user", e);
            NotificationUtil.showError("Unexpected error occurred");
        }
    }

    /** Only what differs from the opened row, which may be old: sending all of it would undo a concurrent change. */
    private static UserDto changes(final UserResponseDto original, final UserDto edited) {
        final var dto = new UserDto();
        dto.setPublicId(edited.getPublicId());
        dto.setUsername(changed(original.getUsername(), edited.getUsername()));
        // null means unchanged, so a cleared email goes as ""
        dto.setEmail(changed(Objects.toString(original.getEmail(), ""), edited.getEmail()));
        dto.setRankPublicId(changed(original.getRankPublicId(), edited.getRankPublicId()));
        dto.setBanned(changed(Boolean.TRUE.equals(original.getBanned()), edited.isBanned()));
        dto.setActivated(changed(Boolean.TRUE.equals(original.getActivated()), edited.isActivated()));
        return dto;
    }

    @Nullable
    private static <T> T changed(@Nullable final T before, @Nullable final T after) {
        return Objects.equals(before, after) ? null : after;
    }

    private boolean isValidPassword(@Nullable final String password) {
        return password != null && password.length() >= MIN_PASSWORD_LENGTH && password.length() <= MAX_PASSWORD_LENGTH
                && PASSWORD_PATTERN.matcher(password).matches();
    }
}

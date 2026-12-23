package de.vptr.midas.gui.component.dialog;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.binder.ValidationResult;
import com.vaadin.flow.data.validator.StringLengthValidator;

import de.vptr.midas.gui.dto.PasswordChangeDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.NotificationUtil;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Dialog for changing the current user's password.
 */
public class ChangePasswordDialog extends FormDialog {

    private final transient UserService userService;
    private final Runnable onAuthFailure;
    private final Binder<PasswordChangeDto> binder = new Binder<>(PasswordChangeDto.class);

    private final PasswordField currentPasswordField = new PasswordField("Current Password");
    private final PasswordField newPasswordField = new PasswordField("New Password");
    private final PasswordField confirmPasswordField = new PasswordField("Confirm New Password");

    /**
     * Creates a new ChangePasswordDialog.
     *
     * @param userService
     *            the user service
     * @param onAuthFailure
     *            run when the session has expired
     */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP2", justification = "Services are singleton beans")
    public ChangePasswordDialog(final UserService userService, final Runnable onAuthFailure) {
        super("400px");
        this.userService = userService;
        this.onAuthFailure = onAuthFailure;
        this.setHeaderTitle("Change Password");

        this.initFields();
        this.add(this.createFormLayout());
        this.getFooter().add(this.createButtonLayout());
    }

    private void initFields() {
        this.currentPasswordField.setRequired(true);
        this.newPasswordField.setRequired(true);
        this.confirmPasswordField.setRequired(true);
        this.newPasswordField.setMaxLength(72);
        this.confirmPasswordField.setMaxLength(72);

        this.binder.forField(this.currentPasswordField).asRequired("Current password is required")
                .bind(PasswordChangeDto::getCurrentPassword, PasswordChangeDto::setCurrentPassword);

        this.binder.forField(this.newPasswordField).asRequired("New password is required")
                .withValidator(new StringLengthValidator("Password must be between 8 and 72 characters", 8, 72))
                .withValidator(value -> value.matches(".*[0-9].*"), "Must contain at least one digit")
                .withValidator(value -> value.matches(".*[a-z].*"), "Must contain at least one lowercase letter")
                .withValidator(value -> value.matches(".*[A-Z].*"), "Must contain at least one uppercase letter")
                .withValidator(value -> value.matches(".*[@#$%^&+=!].*"),
                        "Must contain at least one special character (@#$%^&+=!)")
                .bind(PasswordChangeDto::getNewPassword, PasswordChangeDto::setNewPassword);

        this.binder.forField(this.confirmPasswordField).asRequired("Please confirm your new password")
                .withValidator((value, context) -> {
                    if (value.equals(this.newPasswordField.getValue())) {
                        return ValidationResult.ok();
                    }
                    return ValidationResult.error("Passwords do not match");
                }).bind(ignore -> "", (ignore, value) -> {
                });
    }

    private FormLayout createFormLayout() {
        final var formLayout = new FormLayout();
        formLayout.add(this.currentPasswordField, this.newPasswordField, this.confirmPasswordField);
        formLayout.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1));
        return formLayout;
    }

    private HorizontalLayout createButtonLayout() {
        final var saveButton = new Button("Change Password", ignore -> this.save());
        saveButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        final var cancelButton = new Button("Cancel", ignore -> this.close());

        return new HorizontalLayout(saveButton, cancelButton);
    }

    private void save() {
        final var dto = new PasswordChangeDto();
        if (this.binder.writeBeanIfValid(dto)) {
            try {
                this.userService.changePassword(dto);
                this.showConfirmation();
            } catch (final AuthenticationException e) {
                this.close();
                this.onAuthFailure.run();
            } catch (final ServiceException e) {
                NotificationUtil.showError("Failed to change password: " + e.getMessage());
            }
        }
    }

    /**
     * Confirms the change in place of the form. The page has to be loaded anew, since its push is off and may not be
     * switched on again (see {@code AuthService.renewSession}); a notification would be lost with the page.
     */
    private void showConfirmation() {
        this.removeAll();
        this.add(new Paragraph("Your password has been changed. Other browsers have to sign in again."));
        this.getFooter().removeAll();
        final var okButton = new Button("OK", ignore -> UI.getCurrentOrThrow().getPage().reload());
        okButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        this.getFooter().add(okButton);
        this.setCloseOnEsc(false);
    }
}

package de.vptr.midas.gui.service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import de.vptr.midas.gui.client.UserClient;
import de.vptr.midas.gui.client.UserClient.DeleteUserRequest;
import de.vptr.midas.gui.client.UserClient.GetAllUsersRequest;
import de.vptr.midas.gui.client.UserClient.GetUserByUsernameRequest;
import de.vptr.midas.gui.client.UserClient.GetUserRequest;
import de.vptr.midas.gui.client.UserClient.PatchUserRequest;
import de.vptr.midas.gui.client.UserClient.SearchUsersRequest;
import de.vptr.midas.gui.dto.PasswordChangeDto;
import de.vptr.midas.gui.dto.UserDto;
import de.vptr.midas.gui.dto.UserResponseDto;
import de.vptr.midas.gui.util.LogSanitizer;
import de.vptr.midas.gui.util.PaginationParamUtil;
import de.vptr.midas.gui.util.ServiceHelper;

/** Service for user operations. */
@ApplicationScoped
public class UserService {

    private static final Logger LOG = Logger.getLogger(UserService.class);

    @Inject
    @RestClient
    UserClient userClient;

    @Inject
    AuthService authService;

    /** Returns the all users. */
    public List<UserResponseDto> getAllUsers(final Integer page, final Integer size) {
        LOG.debug("Fetching all users");
        final Integer safePage = PaginationParamUtil.sanitizePage(page);
        final Integer safeSize = PaginationParamUtil.sanitizeSize(size);
        return ServiceHelper.execute(
                () -> this.userClient.getAllUsers(GetAllUsersRequest.newInstance().page(safePage).size(safeSize)),
                this.authService, LOG, "fetching users");
    }

    /** Returns the current user, or empty if the backend does not find it. */
    public Optional<UserResponseDto> getCurrentUser() {
        LOG.debug("Fetching current user");
        return ServiceHelper.executeOptional(() -> this.userClient.getCurrentUser(), this.authService, LOG,
                "fetching current user");
    }

    /** Returns the user by id, or empty if it does not exist. */
    public Optional<UserResponseDto> getUserById(final String id) {
        LOG.debugf("Fetching user with ID: %s", LogSanitizer.sanitize(id));
        return ServiceHelper.executeOptional(() -> this.userClient.getUser(GetUserRequest.newInstance().publicId(id)),
                this.authService, LOG, "fetching user " + id);
    }

    /** Returns the user by username, or empty if it does not exist. */
    public Optional<UserResponseDto> getUserByUsername(final String username) {
        LOG.debugf("Fetching user with username: %s", LogSanitizer.sanitize(username));
        return ServiceHelper.executeOptional(
                () -> this.userClient.getUserByUsername(GetUserByUsernameRequest.newInstance().username(username)),
                this.authService, LOG, "fetching user by username " + username);
    }

    /** Creates a new user. */
    public UserResponseDto createUser(final UserDto user) {
        LOG.debugf("Creating new user: %s", LogSanitizer.sanitize(user.getUsername()));
        return ServiceHelper.execute(() -> this.userClient.createUser(user), this.authService, LOG, "creating user",
                "Failed to create user");
    }

    /** Changes the fields of the user that are set, and leaves the others as they are. */
    public UserResponseDto updateUser(final UserDto user) {
        final var userId = Objects.requireNonNull(user.getPublicId(), "User ID must not be null for update");
        LOG.debugf("Updating user: %s", LogSanitizer.sanitize(userId));
        return ServiceHelper.execute(
                () -> this.userClient.patchUser(PatchUserRequest.newInstance().publicId(userId), user),
                this.authService, LOG, "updating user " + userId, "Failed to update user");
    }

    /** Handles the delete user operation. */
    public void deleteUser(final String id) {
        LOG.debugf("Deleting user: %s", LogSanitizer.sanitize(id));
        ServiceHelper.executeVoid(() -> this.userClient.deleteUser(DeleteUserRequest.newInstance().publicId(id)),
                this.authService, LOG, "deleting user " + id);
    }

    /** Handles the search users operation. */
    public List<UserResponseDto> searchUsers(final String query) {
        LOG.debugf("Searching users with query: %s", LogSanitizer.sanitize(query));
        return ServiceHelper.execute(() -> this.userClient.searchUsers(SearchUsersRequest.newInstance().query(query)),
                this.authService, LOG, "searching users");
    }

    /**
     * Changes the password for the current user, who stays signed in, in a new servlet session: see
     * {@link AuthService#replacePassword} for what the caller has to do then.
     */
    public void changePassword(final PasswordChangeDto passwordChangeDto) {
        LOG.debug("Changing password for current user");
        ServiceHelper.executeVoid(() -> this.userClient.changePassword(passwordChangeDto), this.authService, LOG,
                "changing password");
        this.authService.replacePassword(Objects.requireNonNull(passwordChangeDto.getNewPassword()));
    }
}

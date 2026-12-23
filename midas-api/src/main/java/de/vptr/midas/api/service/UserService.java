package de.vptr.midas.api.service;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidationException;
import jakarta.validation.Validator;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import de.vptr.midas.api.dto.PasswordChangeDto;
import de.vptr.midas.api.dto.UserDto;
import de.vptr.midas.api.dto.UserRankResponseDto;
import de.vptr.midas.api.dto.UserResponseDto;
import de.vptr.midas.api.entity.UserEntity;
import de.vptr.midas.api.entity.UserRankEntity;
import de.vptr.midas.api.security.EncryptionService;
import de.vptr.midas.api.security.PasswordHashingService;
import de.vptr.midas.api.util.EntityValidator;
import de.vptr.midas.api.util.SearchQueryUtil;
import de.vptr.midas.api.util.UsernameUtil;
import io.quarkus.cache.CacheInvalidateAll;

/** Service for user business logic. */
@ApplicationScoped
public class UserService {

    /** Refusal message for a PUT or PATCH that would set the caller's own password. */
    public static final String OWN_PASSWORD_MESSAGE =
            "You can change your own password only with the current one, through POST /users/me/password";

    /** The Administrator rank seeded by V1. */
    private static final String ADMIN_RANK_PUBLIC_ID = "01AN4Z07BY79KA1307SR9X4MV3";

    @Inject
    UserResponseAssembler userResponseAssembler;

    @Inject
    PasswordHashingService passwordHashingService;

    @Inject
    EncryptionService encryptionService;

    @Inject
    Validator validator;

    @Inject
    AdministratorGuard administratorGuard;

    @ConfigProperty(name = "midas.default-rank-public-id")
    @Nullable
    String defaultRankPublicId;

    /** Returns all users with default pagination. */
    public List<UserResponseDto> getAllUsers() {
        return this.getAllUsers(0, 20);
    }

    /** Returns all users with the given pagination. */
    public List<UserResponseDto> getAllUsers(final int page, final int size) {
        final List<UserEntity> users = UserEntity
                .find("SELECT u FROM UserEntity u LEFT JOIN FETCH u.rank ORDER BY u.publicId").page(page, size).list();
        return this.userResponseAssembler.toResponseDtos(users);
    }

    /** Returns the user with the given username, whatever its case. */
    public Optional<UserResponseDto> findByUsername(@Nullable final String username) {
        return findEntityByUsername(username).map(this.userResponseAssembler::toResponseDto);
    }

    /** Returns the caller's own user, the only one that carries its rank's permissions. */
    public Optional<UserResponseDto> findCurrentUser(final String username) {
        return findEntityByUsername(username).map(user -> {
            final var response = this.userResponseAssembler.toResponseDto(user);
            response.rank = new UserRankResponseDto(user.rank);
            return response;
        });
    }

    private static Optional<UserEntity> findEntityByUsername(@Nullable final String username) {
        return UserEntity.find("SELECT u FROM UserEntity u LEFT JOIN FETCH u.rank WHERE u.username = ?1",
                UsernameUtil.normalize(username)).firstResultOptional();
    }

    /** Returns the user with the given publicId. */
    public Optional<UserResponseDto> findById(final String publicId) {
        return UserEntity.find("SELECT u FROM UserEntity u LEFT JOIN FETCH u.rank WHERE u.publicId = ?1", publicId)
                .<UserEntity>firstResultOptional().map(this.userResponseAssembler::toResponseDto);
    }

    /** Returns the user with the given email. */
    public Optional<UserResponseDto> findByEmail(@Nullable final String email) {
        final String blindIndex = this.encryptionService.generateBlindIndex(email);
        return UserEntity
                .find("SELECT u FROM UserEntity u LEFT JOIN FETCH u.rank WHERE u.emailBlindIndex = ?1", blindIndex)
                .<UserEntity>firstResultOptional().map(this.userResponseAssembler::toResponseDto);
    }

    /**
     * Normalizes email field by converting empty/blank strings to null. This ensures that only null or valid email
     * addresses are stored in the database, preventing unique constraint violations from multiple empty strings.
     */
    @Nullable
    private String normalizeEmail(@Nullable final String email) {
        if (email == null || email.trim().isEmpty()) {
            return null;
        }
        return email.trim();
    }

    /** Creates a new user without a caller, so without a {@link PrivilegeCeiling}. */
    public UserResponseDto createUser(final UserDto userDto) {
        return this.createUser(userDto, null);
    }

    /**
     * Creates a new user for the given caller, who cannot give it a rank above their own, except the configured default
     * rank that every new account may get. The fields the caller's rank may not set take a new user's defaults.
     */
    @Transactional
    @CacheInvalidateAll(cacheName = "user-ranks")
    public UserResponseDto createUser(final UserDto userDto, @Nullable final String currentUsername) {
        final PrivilegeCeiling ceiling = PrivilegeCeiling.of(currentUsername);
        keepRoleGatedFields(userDto, null, ceiling);
        userDto.username = UsernameUtil.normalize(userDto.username);
        // Check for duplicate username
        EntityValidator.checkUnique(this.findByUsername(userDto.username), "Username", userDto.username,
                "already taken");

        // Normalize email and check for duplicate email only if email is provided
        final String normalizedEmail = this.normalizeEmail(userDto.email);
        if (normalizedEmail != null) {
            EntityValidator.checkUnique(this.findByEmail(normalizedEmail), "Email", normalizedEmail, "already in use");
        }

        final UserEntity user = this.buildUserEntity(userDto, normalizedEmail);
        if (user.rank != null && !Objects.equals(user.rank.publicId, this.defaultRankPublicId)) {
            ceiling.requireCanGrant(user.rank);
        }
        user.persistAndFlush();
        return this.userResponseAssembler.toResponseDto(user);
    }

    /** Tells whether any user account exists. */
    public boolean hasUsers() {
        return UserEntity.count() > 0;
    }

    /**
     * Creates the initial admin account, but only while no user exists. Once any account exists, it does nothing, so it
     * cannot be used to escalate privileges.
     *
     * @return true if the admin was created, false if users already exist
     * @throws ConstraintViolationException
     *             if the username or password violates the {@link UserDto} rules for a new user
     */
    @Transactional
    public boolean createInitialAdmin(final String username, final String password) {
        if (this.hasUsers()) {
            return false;
        }
        final var admin = new UserDto(username, password, null, ADMIN_RANK_PUBLIC_ID, false, true);
        final var violations = this.validator.validate(admin, UserDto.OnCreate.class);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        this.createUser(admin);
        return true;
    }

    private UserEntity buildUserEntity(final UserDto userDto, @Nullable final String normalizedEmail) {
        final UserEntity user = new UserEntity();
        user.username = userDto.username;
        user.email = normalizedEmail;
        user.emailBlindIndex = this.encryptionService.generateBlindIndex(normalizedEmail);
        user.banned = Boolean.TRUE.equals(userDto.banned);
        user.activated = Boolean.TRUE.equals(userDto.activated);

        this.applyPassword(user, userDto.password);
        this.applyRank(user, userDto.rankPublicId, true);

        return user;
    }

    /** Updates the user with the given publicId without a caller, so without a {@link PrivilegeCeiling}. */
    public UserResponseDto updateUser(final String publicId, final UserDto userDto) {
        return this.updateUser(publicId, userDto, null);
    }

    /** Updates the user with the given publicId within the caller's {@link PrivilegeCeiling}. */
    @Transactional
    @CacheInvalidateAll(cacheName = "user-ranks")
    public UserResponseDto updateUser(final String publicId, final UserDto userDto,
            @Nullable final String currentUsername) {
        return this.administratorGuard.guard(() -> {
            final PrivilegeCeiling ceiling = PrivilegeCeiling.of(currentUsername);
            final UserEntity existingUser = findForChange(publicId, ceiling);
            refuseOwnPassword(userDto, existingUser, currentUsername);
            keepRoleGatedFields(userDto, existingUser, ceiling);
            userDto.username = UsernameUtil.normalize(userDto.username);

            // Check for duplicate username (only if username is different from current)
            if (!Objects.equals(userDto.username, existingUser.username)) {
                EntityValidator.checkUnique(this.findByUsername(userDto.username), "Username", userDto.username);
            }

            // Normalize email and check for duplicate email (only if email is different
            // from current)
            final String normalizedEmail = this.normalizeEmail(userDto.email);
            if (!Objects.equals(normalizedEmail, existingUser.email) && normalizedEmail != null) {
                EntityValidator.checkUnique(this.findByEmail(normalizedEmail), "Email", normalizedEmail);
            }

            // Complete replacement (PUT semantics), but for an omitted password, which is kept
            existingUser.username = userDto.username;
            existingUser.email = normalizedEmail;
            existingUser.emailBlindIndex = this.encryptionService.generateBlindIndex(normalizedEmail);
            existingUser.banned = Boolean.TRUE.equals(userDto.banned);
            existingUser.activated = Boolean.TRUE.equals(userDto.activated);

            this.applyPassword(existingUser, userDto.password);
            this.applyRank(existingUser, userDto.rankPublicId, true);
            ceiling.requireCanGrant(existingUser.rank);

            existingUser.persistAndFlush();
            return this.userResponseAssembler.toResponseDto(existingUser);
        });
    }

    /** Partially updates the user with the given publicId without a caller, so without a {@link PrivilegeCeiling}. */
    public UserResponseDto patchUser(final String publicId, final UserDto userDto) {
        return this.patchUser(publicId, userDto, null);
    }

    /** Partially updates the user with the given publicId within the caller's {@link PrivilegeCeiling}. */
    @Transactional
    @CacheInvalidateAll(cacheName = "user-ranks")
    public UserResponseDto patchUser(final String publicId, final UserDto userDto,
            @Nullable final String currentUsername) {
        this.validatePatchedProperties(userDto);
        return this.administratorGuard.guard(() -> {
            final PrivilegeCeiling ceiling = PrivilegeCeiling.of(currentUsername);
            final UserEntity existingUser = findForChange(publicId, ceiling);
            refuseOwnPassword(userDto, existingUser, currentUsername);
            keepRoleGatedFields(userDto, existingUser, ceiling);
            userDto.username = UsernameUtil.normalize(userDto.username);
            this.applyPatchedFields(existingUser, userDto);
            ceiling.requireCanGrant(existingUser.rank);

            existingUser.persistAndFlush();
            return this.userResponseAssembler.toResponseDto(existingUser);
        });
    }

    private void validatePatchedProperties(final UserDto userDto) {
        // A patch omits fields, so the DTO as a whole is not validated; a new username, password or email still is.
        final var violations = new HashSet<ConstraintViolation<UserDto>>();
        if (userDto.username != null) {
            violations.addAll(this.validator.validateProperty(userDto, "username"));
        }
        if (userDto.password != null) {
            violations.addAll(this.validator.validateProperty(userDto, "password"));
        }
        if (userDto.email != null) {
            violations.addAll(this.validator.validateProperty(userDto, "email"));
        }
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
    }

    private void applyPatchedFields(final UserEntity existingUser, final UserDto userDto) {
        if (userDto.username != null) {
            if (!userDto.username.equals(existingUser.username)) {
                EntityValidator.checkUnique(this.findByUsername(userDto.username), "Username", userDto.username);
            }
            existingUser.username = userDto.username;
        }
        if (userDto.email != null) {
            final String normalizedEmail = this.normalizeEmail(userDto.email);
            if (!Objects.equals(normalizedEmail, existingUser.email) && normalizedEmail != null) {
                EntityValidator.checkUnique(this.findByEmail(normalizedEmail), "Email", normalizedEmail);
            }
            existingUser.email = normalizedEmail;
            existingUser.emailBlindIndex = this.encryptionService.generateBlindIndex(normalizedEmail);
        }
        if (userDto.banned != null) {
            existingUser.banned = userDto.banned;
        }
        if (userDto.activated != null) {
            existingUser.activated = userDto.activated;
        }

        this.applyPassword(existingUser, userDto.password);
        this.applyRank(existingUser, userDto.rankPublicId, false);
    }

    /** Loads the user a change applies to, refusing a missing one and one above the caller's ceiling. */
    private static UserEntity findForChange(final String publicId, final PrivilegeCeiling ceiling) {
        final UserEntity user = UserEntity.find("publicId", publicId).firstResult();
        if (user == null) {
            throw new WebApplicationException("User not found", Response.Status.NOT_FOUND);
        }
        ceiling.requireCanManageUser(user.rank);
        return user;
    }

    /**
     * Refuses a password for the caller's own account, which the caller changes only through {@link #changePassword},
     * since it asks for the current one (#95). It compares the stored username, so it runs before a new one is applied.
     */
    private static void refuseOwnPassword(final UserDto userDto, final UserEntity user,
            @Nullable final String currentUsername) {
        if (userDto.password != null && currentUsername != null && currentUsername.equals(user.username)) {
            throw new ValidationException(OWN_PASSWORD_MESSAGE);
        }
    }

    /**
     * Keeps the fields the caller's rank may not set at the user's current values, or for a new user (null) at its
     * defaults: the default rank, not banned and not activated. It runs in the change's transaction, inside the
     * {@link AdministratorGuard} lock on the paths that take it, so a concurrent change to them is never written back.
     */
    private static void keepRoleGatedFields(final UserDto userDto, @Nullable final UserEntity user,
            final PrivilegeCeiling ceiling) {
        if (!ceiling.holds("user-rank:edit")) {
            userDto.rankPublicId = user != null && user.rank != null ? user.rank.publicId : null;
        }
        if (!ceiling.holds("admin:view")) {
            userDto.banned = user != null && user.banned;
            userDto.activated = user != null && user.activated;
        }
    }

    /** Changes the password for the given username. */
    @Transactional
    public void changePassword(final String username, final PasswordChangeDto passwordChangeDto) {
        final UserEntity user = UserEntity.find("username", username).firstResult();
        if (user == null) {
            throw new WebApplicationException("User not found", Response.Status.NOT_FOUND);
        }

        // Re-verification: Check if user is banned or inactive
        if (user.banned) {
            throw new WebApplicationException("User is banned", Response.Status.FORBIDDEN);
        }
        if (!user.activated) {
            throw new WebApplicationException("User is not activated", Response.Status.FORBIDDEN);
        }

        // Verify current password
        if (!this.passwordHashingService.verifyPassword(passwordChangeDto.currentPassword, user.password)) {
            // Not 401: the request itself is authenticated, and clients treat 401 as an expired session.
            throw new WebApplicationException("Invalid current password", 422);
        }

        // Apply new password
        this.applyPassword(user, passwordChangeDto.newPassword);
        user.persistAndFlush();
    }

    private void applyPassword(final UserEntity user, @Nullable final String password) {
        if (password != null && !password.trim().isEmpty()) {
            final var hashedPassword = this.passwordHashingService.hashPassword(password);
            user.password = hashedPassword;
        }
    }

    private void applyRank(final UserEntity user, @Nullable final String rankPublicId, final boolean useDefault) {
        if (rankPublicId != null) {
            final UserRankEntity rank = UserRankEntity.find("publicId", rankPublicId).firstResult();
            if (rank == null) {
                throw new ValidationException("Rank with Public ID " + rankPublicId + " not found");
            }
            user.rank = rank;
        } else if (useDefault) {
            if (this.defaultRankPublicId == null) {
                throw new ValidationException("Default rank Public ID is not configured");
            }
            final UserRankEntity defaultRank = UserRankEntity.find("publicId", this.defaultRankPublicId).firstResult();
            if (defaultRank == null) {
                throw new ValidationException("Default rank with Public ID " + this.defaultRankPublicId + " not found");
            }
            user.rank = defaultRank;
        }
    }

    /** Deletes the user with the given publicId without a caller, so without a {@link PrivilegeCeiling}. */
    public boolean deleteUser(final String publicId) {
        return this.deleteUser(publicId, null);
    }

    /** Deletes the user with the given publicId within the caller's {@link PrivilegeCeiling}. */
    @Transactional
    @CacheInvalidateAll(cacheName = "user-ranks")
    public boolean deleteUser(final String publicId, @Nullable final String currentUsername) {
        return this.administratorGuard.guard(() -> {
            final PrivilegeCeiling ceiling = PrivilegeCeiling.of(currentUsername);
            UserEntity.<UserEntity>find("publicId", publicId).firstResultOptional()
                    .ifPresent(user -> ceiling.requireCanManageUser(user.rank));
            return UserEntity.delete("publicId", publicId) > 0;
        });
    }

    /** Returns all users matching the given query. */
    public List<UserResponseDto> searchUsers(final String query) {
        final String searchTerm = SearchQueryUtil.toContainsLikePattern(query);
        if (searchTerm == null) {
            return this.getAllUsers();
        }
        final List<UserEntity> users = SearchQueryUtil.applyDefaultSearchLimit(UserEntity.find("""
                SELECT u FROM UserEntity u LEFT JOIN FETCH u.rank \
                WHERE LOWER(u.username) LIKE ?1 ESCAPE '\\'""", searchTerm)).list();
        return this.userResponseAssembler.toResponseDtos(users);
    }
}

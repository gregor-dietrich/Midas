package de.vptr.midas.api.dto;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.groups.Default;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/** Data transfer object for user data. */
public class UserDto {

    /** Validation group for a new user: the default constraints, and the password is required. */
    public interface OnCreate extends Default {
    }

    @NotBlank(message = "Username is required")
    @Size(min = 3, max = 50, message = "Username must be between 3 and 50 characters")
    // Basic Auth splits the credentials at the first colon (RFC 7617), so a user named a:b could never log in (#55).
    // The allowlist excludes it, and as only ASCII passes, invisible characters and lookalike letters of other scripts
    // too (#82).
    @Pattern(regexp = "^[a-zA-Z0-9._-]*$",
            message = "Username may contain only the letters a-z, digits, '.', '_' and '-'")
    @Nullable
    public String username;

    @NotBlank(message = "Password is required", groups = OnCreate.class)
    @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
    @Pattern(regexp = "^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[@#$%^&+=!]).*$",
            message = "Password must contain at least one digit, one lowercase, one uppercase letter and one "
                    + "special character (@#$%^&+=!)")
    @Schema(description = "Required when creating a user; leave it out on PUT or PATCH to keep the current one.")
    @Nullable
    public String password;

    @Email(message = "Email must be valid")
    @Size(max = 255, message = "Email must not exceed 255 characters")
    @Nullable
    public String email;

    @Nullable
    public String rankPublicId;

    @Nullable
    public Boolean banned;

    @Nullable
    public Boolean activated;

    public UserDto() {
    }

    /** Creates a new instance. */
    public UserDto(@Nullable final String username, @Nullable final String password, @Nullable final String email,
            @Nullable final String rankPublicId, @Nullable final Boolean banned, @Nullable final Boolean activated) {
        this.username = username;
        this.password = password;
        this.email = email;
        this.rankPublicId = rankPublicId;
        this.banned = banned;
        this.activated = activated;
    }
}

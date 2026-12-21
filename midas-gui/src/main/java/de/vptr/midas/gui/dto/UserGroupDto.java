package de.vptr.midas.gui.dto;

import jakarta.annotation.Nullable;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Data transfer object for user group. */
public class UserGroupDto {

    @JsonProperty("publicId")
    @Nullable
    private String publicId;

    @JsonProperty("name")
    @Nullable
    private String name;

    public UserGroupDto() {
        // Default constructor for Jackson
    }

    public UserGroupDto(@Nullable final String publicId, final String name) {
        this.publicId = publicId;
        this.name = name;
    }

    // Getters and setters
    @Nullable
    public String getPublicId() {
        return this.publicId;
    }

    public void setPublicId(@Nullable final String publicId) {
        this.publicId = publicId;
    }

    @Nullable
    public String getName() {
        return this.name;
    }

    public void setName(@Nullable final String name) {
        this.name = name;
    }

    /** Creates the editable form of a group the backend returned. */
    public static UserGroupDto from(final UserGroupResponseDto response) {
        final var dto = new UserGroupDto();
        dto.setPublicId(response.getPublicId());
        dto.setName(response.getName());
        return dto;
    }
}

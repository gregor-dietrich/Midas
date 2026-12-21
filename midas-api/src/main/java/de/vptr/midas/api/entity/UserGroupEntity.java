package de.vptr.midas.api.entity;

import java.time.LocalDateTime;

import jakarta.annotation.Nullable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/** JPA entity representing a user group. */
@Entity
@Table(name = "user_groups")
public class UserGroupEntity extends BaseEntity {

    @NotBlank
    @Nullable
    public String name;

    @Generated(event = EventType.INSERT)
    @Nullable
    public LocalDateTime created;

    @Generated(event = EventType.UPDATE)
    @Column(name = "last_edit")
    @Nullable
    public LocalDateTime lastEdit;

    // Helper method to find group by name
    public static UserGroupEntity findByName(final String name) {
        return find("name", name).firstResult();
    }
}

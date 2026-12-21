package de.vptr.midas.api.entity;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.annotation.Nullable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/** JPA entity representing a user account. */
@Entity
@Table(name = "user_accounts")
public class AccountEntity extends BaseEntity {

    @NotBlank
    @Column(unique = true)
    @Nullable
    public String name;

    @Generated(event = EventType.INSERT)
    @Nullable
    public LocalDateTime created;

    @Generated(event = EventType.UPDATE)
    @Column(name = "last_edit")
    @Nullable
    public LocalDateTime lastEdit;

    @OneToMany(mappedBy = "account")
    @Nullable
    public List<UserAccountMetaEntity> userAccountMetas;

    // Helper method to find account by name
    public static AccountEntity findByName(final String name) {
        return find("name", name).firstResult();
    }
}

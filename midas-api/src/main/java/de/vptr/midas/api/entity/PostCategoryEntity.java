package de.vptr.midas.api.entity;

import java.time.LocalDateTime;

import jakarta.annotation.Nullable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/** JPA entity representing a post category. */
@Entity
@Table(name = "post_categories")
public class PostCategoryEntity extends BaseEntity {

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    @Nullable
    public PostCategoryEntity parent;

    // Helper method to check if this is a root category
    /** Returns true if this category has no parent. */
    public boolean isRootCategory() {
        return this.parent == null;
    }
}

package de.vptr.midas.api.dto;

import java.time.LocalDateTime;

import jakarta.annotation.Nullable;

import de.vptr.midas.api.entity.UserRankEntity;

/** Data transfer object for user rank response data. */
public class UserRankResponseDto extends BaseUserRankDto {

    @Nullable
    public String publicId;
    @Nullable
    public String name;

    // Computed fields
    @Nullable
    public Long usersCount;
    @Nullable
    public LocalDateTime created;
    @Nullable
    public LocalDateTime lastEdit;

    /**
     * Creates a new instance with pre-computed user count.
     */
    public UserRankResponseDto(@Nullable final UserRankEntity entity, final long usersCount) {
        this(entity);
        if (entity != null) {
            this.usersCount = usersCount;
            this.created = entity.created;
            this.lastEdit = entity.lastEdit;
        }
    }

    /**
     * Creates a new instance with the ID, the name and the permissions only.
     */
    public UserRankResponseDto(@Nullable final UserRankEntity entity) {
        if (entity != null) {
            this.publicId = entity.publicId;
            this.name = entity.name;

            this.adminView = entity.adminView;
            this.pageAdd = entity.pageAdd;
            this.pageDelete = entity.pageDelete;
            this.pageEdit = entity.pageEdit;
            this.postAdd = entity.postAdd;
            this.postDelete = entity.postDelete;
            this.postEdit = entity.postEdit;
            this.postCategoryAdd = entity.postCategoryAdd;
            this.postCategoryDelete = entity.postCategoryDelete;
            this.postCategoryEdit = entity.postCategoryEdit;
            this.postCommentAdd = entity.postCommentAdd;
            this.postCommentDelete = entity.postCommentDelete;
            this.postCommentEdit = entity.postCommentEdit;
            this.userAdd = entity.userAdd;
            this.userDelete = entity.userDelete;
            this.userEdit = entity.userEdit;
            this.userGroupAdd = entity.userGroupAdd;
            this.userGroupDelete = entity.userGroupDelete;
            this.userGroupEdit = entity.userGroupEdit;
            this.userAccountAdd = entity.userAccountAdd;
            this.userAccountDelete = entity.userAccountDelete;
            this.userAccountEdit = entity.userAccountEdit;
            this.userRankAdd = entity.userRankAdd;
            this.userRankDelete = entity.userRankDelete;
            this.userRankEdit = entity.userRankEdit;
        }
    }
}

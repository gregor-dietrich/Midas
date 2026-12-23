package de.vptr.midas.api.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.validation.ValidationException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import de.vptr.midas.api.dto.PostCommentDto;
import de.vptr.midas.api.dto.PostCommentResponseDto;
import de.vptr.midas.api.entity.PostCommentEntity;
import de.vptr.midas.api.entity.PostEntity;
import de.vptr.midas.api.entity.UserEntity;
import de.vptr.midas.api.security.HtmlSanitizerService;
import de.vptr.midas.api.util.SearchQueryUtil;
import io.quarkus.hibernate.orm.panache.PanacheQuery;

/**
 * Service for post comment business logic. A comment is readable exactly when its post is: the post is published, or
 * the caller is the post's author, or the caller has {@code admin:view}.
 */
@ApplicationScoped
public class PostCommentService {

    @Inject
    AdminAccessService adminAccessService;

    @Inject
    HtmlSanitizerService htmlSanitizer;

    /** Returns all comments with default pagination. */
    public List<PostCommentResponseDto> getAllComments(final String currentUsername) {
        return this.getAllComments(0, 20, currentUsername);
    }

    /** Returns all comments with the given pagination. */
    public List<PostCommentResponseDto> getAllComments(final int page, final int size, final String currentUsername) {
        final var comments = this.findReadable(currentUsername, "ORDER BY c.created DESC, c.id DESC", Map.of())
                .page(page, size).list();
        return comments.stream().map(PostCommentResponseDto::new).toList();
    }

    /** Returns the comment with the given publicId. */
    public Optional<PostCommentResponseDto> findById(final String publicId, final String currentUsername) {
        return this.findReadableByPublicId(publicId, currentUsername).map(PostCommentResponseDto::new);
    }

    /** Returns all comments for the given post with pagination, oldest first. */
    public List<PostCommentResponseDto> findByPostPublicId(final String postPublicId, final int page, final int size,
            final String currentUsername) {
        final var comments =
                this.findReadable(currentUsername, "AND p.publicId = :post ORDER BY c.id", Map.of("post", postPublicId))
                        .page(page, size).list();
        return comments.stream().map(PostCommentResponseDto::new).toList();
    }

    /** Returns all comments by the given user with pagination, oldest first. */
    public List<PostCommentResponseDto> findByUserPublicId(final String userPublicId, final int page, final int size,
            final String currentUsername) {
        final var comments = this.findReadable(currentUsername, "AND c.user.publicId = :user ORDER BY c.id",
                Map.of("user", userPublicId)).page(page, size).list();
        return comments.stream().map(PostCommentResponseDto::new).toList();
    }

    /** Returns the most recent comments up to the given limit. */
    public List<PostCommentResponseDto> findRecentComments(final int limit, final String currentUsername) {
        return this.getAllComments(0, limit, currentUsername);
    }

    /** Creates a new comment, assigning the current user. */
    @Transactional
    public PostCommentResponseDto createComment(final PostCommentDto dto, final String currentUsername) {
        final PostEntity existingPost = PostEntity.find("publicId", dto.postPublicId).firstResult();
        if (existingPost == null || !Boolean.TRUE.equals(existingPost.published)) {
            throw new ValidationException("Post with Public ID " + dto.postPublicId + " not found or not published");
        }
        if (existingPost.commentable == null || !existingPost.commentable) {
            throw new ValidationException("Comments are not allowed on this post.");
        }
        final PostCommentEntity comment = new PostCommentEntity();
        comment.content = this.htmlSanitizer.sanitizeComment(dto.content);
        comment.post = existingPost;
        comment.user = (UserEntity) UserEntity.find("username", currentUsername).firstResultOptional()
                .orElseThrow(() -> new WebApplicationException("User with username '" + currentUsername + "' not found",
                        Response.Status.NOT_FOUND));
        comment.persistAndFlush();
        return new PostCommentResponseDto(comment);
    }

    /** Updates the comment with the given publicId. */
    @Transactional
    public PostCommentResponseDto updateComment(final String publicId, final PostCommentDto dto,
            final String currentUsername) {
        final var existingComment = this.requireReadable(publicId, currentUsername);
        this.verifyCommentOwnership(currentUsername, existingComment, "Access denied to edit comment");
        existingComment.content = this.htmlSanitizer.sanitizeComment(dto.content);
        existingComment.persistAndFlush();
        return new PostCommentResponseDto(existingComment);
    }

    /** Partially updates the comment with the given publicId. */
    @Transactional
    public PostCommentResponseDto patchComment(final String publicId, final PostCommentDto dto,
            final String currentUsername) {
        final var existingComment = this.requireReadable(publicId, currentUsername);
        this.verifyCommentOwnership(currentUsername, existingComment, "Access denied to patch comment");
        if (dto.content != null) {
            existingComment.content = this.htmlSanitizer.sanitizeComment(dto.content);
        }
        existingComment.persistAndFlush();
        return new PostCommentResponseDto(existingComment);
    }

    /** Deletes the comment with the given publicId. */
    @Transactional
    public boolean deleteComment(final String publicId, @Nullable final String currentUsername) {
        // Not findReadable: people may delete their own comment on a hidden post.
        final PostCommentEntity existingComment = PostCommentEntity.find("publicId", publicId).firstResult();
        if (existingComment == null) {
            return false;
        }

        this.verifyCommentOwnership(currentUsername, existingComment, "Access denied to delete comment");

        return PostCommentEntity.delete("publicId", publicId) > 0;
    }

    /** Returns all comments matching the given query. */
    public List<PostCommentResponseDto> searchComments(final String query, final String currentUsername) {
        final String searchTerm = SearchQueryUtil.toContainsLikePattern(query);
        if (searchTerm == null) {
            return this.getAllComments(currentUsername);
        }
        final var comments = SearchQueryUtil.applyDefaultSearchLimit(this.findReadable(currentUsername,
                "AND (LOWER(c.content) LIKE :term ESCAPE '\\' OR LOWER(c.user.username) LIKE :term ESCAPE '\\')",
                Map.of("term", searchTerm))).list();

        return comments.stream().map(PostCommentResponseDto::new).toList();
    }

    /** Returns comments within the given date range. */
    public List<PostCommentResponseDto> findByDateRange(final LocalDate startDate, final LocalDate endDate,
            final String currentUsername) {
        if (startDate == null || endDate == null) {
            return List.of();
        }

        final LocalDateTime startDateTime = startDate.atStartOfDay();
        final LocalDateTime endDateTime = endDate.atTime(LocalTime.MAX);

        final var comments = this.findReadable(currentUsername, "AND c.created >= :start AND c.created <= :end",
                Map.of("start", startDateTime, "end", endDateTime)).list();

        return comments.stream().map(PostCommentResponseDto::new).toList();
    }

    private Optional<PostCommentEntity> findReadableByPublicId(final String publicId, final String currentUsername) {
        return this.findReadable(currentUsername, "AND c.publicId = :id", Map.of("id", publicId)).firstResultOptional();
    }

    private PostCommentEntity requireReadable(final String publicId, final String currentUsername) {
        return this.findReadableByPublicId(publicId, currentUsername)
                .orElseThrow(() -> new WebApplicationException("Comment not found", Response.Status.NOT_FOUND));
    }

    /** Queries the comments the caller may read; {@code clauses} narrow and sort them. */
    private PanacheQuery<PostCommentEntity> findReadable(final String currentUsername, final String clauses,
            final Map<String, ?> clauseParameters) {
        final var parameters = new HashMap<String, Object>(clauseParameters);
        parameters.put("reader", currentUsername);
        parameters.put("adminView", this.adminAccessService.hasAdminViewAccess(currentUsername));
        // The author is joined explicitly: a path through p.user would drop the comments of posts without one.
        return PostCommentEntity.find(
                "SELECT c FROM PostCommentEntity c LEFT JOIN FETCH c.post p LEFT JOIN p.user author LEFT JOIN FETCH c.user "
                        + "WHERE (p.published = TRUE OR author.username = :reader OR :adminView = TRUE) " + clauses,
                parameters);
    }

    private void verifyCommentOwnership(@Nullable final String currentUsername, final PostCommentEntity existingComment,
            final String deniedMessage) {
        if (currentUsername == null) {
            throw new ValidationException("Authentication required to modify comments.");
        }
        if ((existingComment.user == null || !currentUsername.equals(existingComment.user.username))
                && !this.adminAccessService.hasAdminViewAccess(currentUsername)) {
            throw new WebApplicationException(deniedMessage, Response.Status.FORBIDDEN);
        }
    }
}

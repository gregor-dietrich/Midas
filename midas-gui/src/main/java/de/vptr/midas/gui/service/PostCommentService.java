package de.vptr.midas.gui.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import de.vptr.midas.gui.client.PostCommentClient;
import de.vptr.midas.gui.client.PostCommentClient.DeleteCommentRequest;
import de.vptr.midas.gui.client.PostCommentClient.GetAllCommentsRequest;
import de.vptr.midas.gui.client.PostCommentClient.GetCommentsByDateRangeRequest;
import de.vptr.midas.gui.client.PostCommentClient.GetCommentsByPostRequest;
import de.vptr.midas.gui.client.PostCommentClient.GetCommentsByUserRequest;
import de.vptr.midas.gui.client.PostCommentClient.SearchCommentsRequest;
import de.vptr.midas.gui.client.PostCommentClient.UpdateCommentRequest;
import de.vptr.midas.gui.dto.PostCommentDto;
import de.vptr.midas.gui.dto.PostCommentResponseDto;
import de.vptr.midas.gui.util.LogSanitizer;
import de.vptr.midas.gui.util.PaginationParamUtil;
import de.vptr.midas.gui.util.ServiceHelper;

/** Service for post comment operations. */
@ApplicationScoped
public class PostCommentService {

    private static final Logger LOG = Logger.getLogger(PostCommentService.class);

    @Inject
    @RestClient
    PostCommentClient commentClient;

    @Inject
    AuthService authService;

    @Inject
    Event<String> commentEvent;

    /** Returns the all comments. */
    public List<PostCommentResponseDto> getAllComments(final Integer page, final Integer size) {
        LOG.debug("Fetching all comments");
        final Integer safePage = PaginationParamUtil.sanitizePage(page);
        final Integer safeSize = PaginationParamUtil.sanitizeSize(size);
        return ServiceHelper.execute(
                () -> this.commentClient
                        .getAllComments(GetAllCommentsRequest.newInstance().page(safePage).size(safeSize)),
                this.authService, LOG, "fetching comments");
    }

    /** Returns all comments by post, oldest first. */
    public List<PostCommentResponseDto> getCommentsByPost(final String postId) {
        LOG.infof("Getting comments for post: %s", LogSanitizer.sanitize(postId));
        return ServiceHelper.execute(() -> {
            final var response = PaginationParamUtil.fetchAllPages((page, size) -> this.commentClient.getCommentsByPost(
                    GetCommentsByPostRequest.newInstance().postPublicId(postId).page(page).size(size)));
            LOG.infof("Successfully retrieved %s comments for post %s", response.size(), LogSanitizer.sanitize(postId));
            return response;
        }, this.authService, LOG, "getting comments for post " + postId);
    }

    /** Returns all comments by user, oldest first. */
    public List<PostCommentResponseDto> getCommentsByUser(final String userId) {
        LOG.debugf("Fetching comments for user: %s", LogSanitizer.sanitize(userId));
        return ServiceHelper.execute(
                () -> PaginationParamUtil.fetchAllPages((page, size) -> this.commentClient.getCommentsByUser(
                        GetCommentsByUserRequest.newInstance().userPublicId(userId).page(page).size(size))),
                this.authService, LOG, "fetching comments for user " + userId);
    }

    /** Handles the search comments operation. */
    public List<PostCommentResponseDto> searchComments(final String query) {
        LOG.debugf("Searching comments with query: %s", LogSanitizer.sanitize(query));
        return ServiceHelper.execute(
                () -> this.commentClient.searchComments(SearchCommentsRequest.newInstance().query(query)),
                this.authService, LOG, "searching comments");
    }

    /** Creates a new comment. */
    public PostCommentDto createComment(final PostCommentDto comment) {
        final var postPublicId = comment.getPostPublicId();
        LOG.infof("Creating comment for post: %s",
                LogSanitizer.sanitize(postPublicId != null ? postPublicId : "unknown"));
        final var apiComment = new PostCommentDto();
        apiComment.setContent(comment.getContent());
        apiComment.setPostPublicId(postPublicId);
        final var createdComment =
                PostCommentDto.from(ServiceHelper.execute(() -> this.commentClient.createComment(apiComment),
                        this.authService, LOG, "creating comment", "Failed to create comment"));
        LOG.infof("Successfully created comment: %s", LogSanitizer.sanitize(createdComment.getPublicId()));
        this.commentEvent.fire("comment-created:" + createdComment.getPostPublicId());
        return createdComment;
    }

    /** Updates the comment. */
    public PostCommentDto updateComment(final PostCommentDto comment) {
        final String publicId = Objects.requireNonNull(comment.getPublicId(), "comment.publicId");
        LOG.infof("Updating comment: %s", LogSanitizer.sanitize(publicId));
        final var apiComment = new PostCommentDto();
        apiComment.setContent(comment.getContent());
        final var updatedComment = PostCommentDto.from(ServiceHelper.execute(
                () -> this.commentClient.updateComment(UpdateCommentRequest.newInstance().publicId(publicId),
                        apiComment),
                this.authService, LOG, "updating comment " + publicId, "Failed to update comment"));
        LOG.infof("Successfully updated comment: %s", LogSanitizer.sanitize(updatedComment.getPublicId()));
        return updatedComment;
    }

    /** Handles the delete comment operation. */
    public void deleteComment(final String id) {
        LOG.infof("Deleting comment: %s", LogSanitizer.sanitize(id));
        ServiceHelper.executeVoid(
                () -> this.commentClient.deleteComment(DeleteCommentRequest.newInstance().publicId(id)),
                this.authService, LOG, "deleting comment " + id, "Comment not found");
        LOG.infof("Successfully deleted comment: %s", LogSanitizer.sanitize(id));
    }

    /** Returns the comments by date range. */
    public List<PostCommentResponseDto> getCommentsByDateRange(final LocalDate startDate, final LocalDate endDate) {
        LOG.debugf("Fetching comments by date range: %s to %s", LogSanitizer.sanitize(startDate),
                LogSanitizer.sanitize(endDate));
        return ServiceHelper.execute(
                () -> this.commentClient.getCommentsByDateRange(
                        GetCommentsByDateRangeRequest.newInstance().startDate(startDate).endDate(endDate)),
                this.authService, LOG, "fetching comments by date range");
    }
}

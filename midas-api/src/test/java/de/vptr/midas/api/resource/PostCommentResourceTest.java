package de.vptr.midas.api.resource;

import static de.vptr.midas.api.util.TestDataBuilder.createEmptyJson;
import static de.vptr.midas.api.util.TestDataBuilder.createInvalidJson;
import static de.vptr.midas.api.util.TestDataBuilder.createMalformedJson;
import static de.vptr.midas.api.util.TestUtil.authenticatedGuestRequest;
import static de.vptr.midas.api.util.TestUtil.authenticatedJsonRequest;
import static de.vptr.midas.api.util.TestUtil.authenticatedRequest;
import static de.vptr.midas.api.util.TestUtil.createTestCategory;
import static de.vptr.midas.api.util.TestUtil.createTestComment;
import static de.vptr.midas.api.util.TestUtil.createTestPost;
import static de.vptr.midas.api.util.TestUtil.createTestRank;
import static de.vptr.midas.api.util.TestUtil.createTestUser;
import static de.vptr.midas.api.util.TestUtil.generateUniqueSuffix;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedGetWithJson;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedGetWithNonExistentResource;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPatchWithJson;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithCreation;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithInsufficientRole;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithSyntaxError;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithValidationError;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPutWithJson;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedSearchWithJson;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedAccess;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedPatch;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedPost;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedPut;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.vptr.midas.api.entity.PostCommentEntity;
import de.vptr.midas.api.entity.PostEntity;
import de.vptr.midas.api.util.TestDataBuilder;
import de.vptr.midas.api.util.TestUtil.TestUser;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class PostCommentResourceTest {
    private static final String ENDPOINT_URL = "/api/v1/comments";
    private static final String PASSWORD = "Password123!";
    private static final String UNKNOWN_POST_ID = "01AN4Z07BY79KA1307SR9X4MV5";

    /** A published post of {@code author} with one comment by {@code commenter}, found by its {@code marker}. */
    private record Commented(TestUser author, TestUser commenter, String postId, String commentId, String marker) {
        void withdraw() {
            authenticatedJsonRequest(this.author.username(), PASSWORD).body("{\"published\":false}").when()
                    .patch("/api/v1/posts/" + this.postId).then().statusCode(200);
        }
    }

    /** Author and commenter lack {@code admin:view}; both may write posts and comments. */
    private static Commented createCommented() {
        final var rankId = createTestRank("\"postAdd\":true,\"postEdit\":true,\"postCommentAdd\":true,"
                + "\"postCommentEdit\":true,\"postCommentDelete\":true");
        final var author = createTestUser(rankId, PASSWORD);
        final var commenter = createTestUser(rankId, PASSWORD);
        final String postId = authenticatedJsonRequest(author.username(), PASSWORD)
                .body(TestDataBuilder.createPostJson("Commented", "Content", true, true, author.publicId(),
                        Objects.requireNonNull(createTestCategory())))
                .when().post("/api/v1/posts").then().statusCode(201).extract().path("publicId");
        final String marker = "marker_" + generateUniqueSuffix();
        final String commentId = authenticatedJsonRequest(commenter.username(), PASSWORD)
                .body(TestDataBuilder.createPostCommentJson(marker, postId)).when().post(ENDPOINT_URL).then()
                .statusCode(201).extract().path("publicId");
        return new Commented(author, commenter, postId, commentId, marker);
    }

    @ParameterizedTest
    @CsvSource({ "/<comment>,404", "/post/<post>,200", "/user/<user>,200", "/recent?limit=100,200",
            "/search?query=<marker>,200", "/search,200", "/date-range?startDate=<from>&endDate=<to>,200",
            "?size=100,200" })
    void testCommentOfWithdrawnPost_readableOnlyByPostAuthorAndAdmin(final String path, final int hiddenStatus) {
        final var commented = createCommented();
        commented.withdraw();
        final var today = LocalDate.now(ZoneId.systemDefault());
        final String url =
                ENDPOINT_URL + path.replace("<comment>", commented.commentId()).replace("<post>", commented.postId())
                        .replace("<user>", commented.commenter().publicId()).replace("<marker>", commented.marker())
                        .replace("<from>", today.minusDays(1).toString()).replace("<to>", today.plusDays(1).toString());

        authenticatedJsonRequest(commented.commenter().username(), PASSWORD).when().get(url).then()
                .statusCode(hiddenStatus).body(not(containsString(commented.marker())));
        authenticatedJsonRequest(commented.author().username(), PASSWORD).when().get(url).then().statusCode(200)
                .body(containsString(commented.marker()));
        authenticatedRequest().when().get(url).then().statusCode(200).body(containsString(commented.marker()));
    }

    /** The rule for its comments, which the test above pins. */
    @Test
    void testWithdrawnPost_readableOnlyByAuthorAndAdmin() {
        final var commented = createCommented();
        commented.withdraw();
        final var url = "/api/v1/posts/" + commented.postId();

        authenticatedJsonRequest(commented.commenter().username(), PASSWORD).when().get(url).then().statusCode(404);
        authenticatedJsonRequest(commented.author().username(), PASSWORD).when().get(url).then().statusCode(200);
        authenticatedRequest().when().get(url).then().statusCode(200);
    }

    @Test
    void testRecentComments_pageIsFilledAfterHiddenOnesAreLeftOut() {
        final var visible = createCommented();
        final var newerHidden = createCommented();
        newerHidden.withdraw();

        authenticatedJsonRequest(newerHidden.commenter().username(), PASSWORD).when()
                .get(ENDPOINT_URL + "/recent?limit=1").then().statusCode(200)
                .body("publicId", contains(visible.commentId()));
    }

    @Test
    void testCommentWithoutWriter_changeableAndDeletableOnlyByAdmin() {
        final var commented = createCommented();
        QuarkusTransaction.requiringNew()
                .run(() -> PostCommentEntity.update("user = null where publicId = ?1", commented.commentId()));
        final var url = ENDPOINT_URL + "/" + commented.commentId();
        final var json = TestDataBuilder.createPatchedPostCommentJson();

        authenticatedJsonRequest(commented.commenter().username(), PASSWORD).body(json).when().patch(url).then()
                .statusCode(403).body("message", equalTo("Access denied to patch comment"));
        authenticatedJsonRequest(commented.commenter().username(), PASSWORD).when().delete(url).then().statusCode(403)
                .body("message", equalTo("Access denied to delete comment"));
        authenticatedJsonRequest().body(json).when().patch(url).then().statusCode(200);
        authenticatedRequest().when().delete(url).then().statusCode(204);
    }

    @Test
    void testCreateComment_onHiddenPostAnswersAsForUnknownPost() {
        final var commented = createCommented();
        commented.withdraw();

        for (final var postId : new String[] { commented.postId(), UNKNOWN_POST_ID }) {
            final var json = TestDataBuilder.createDefaultPostCommentJson(postId);
            for (final var request : List.of(authenticatedJsonRequest(commented.commenter().username(), PASSWORD),
                    authenticatedJsonRequest(commented.author().username(), PASSWORD), authenticatedJsonRequest())) {
                request.body(json).when().post(ENDPOINT_URL).then().statusCode(422).body("message",
                        equalTo("Post with Public ID " + postId + " not found or not published"));
            }
        }
    }

    @Test
    void testOwnCommentOnHiddenPost_cannotBeChangedButDeleted() {
        final var commented = createCommented();
        commented.withdraw();
        final String url = ENDPOINT_URL + "/" + commented.commentId();

        authenticatedJsonRequest(commented.commenter().username(), PASSWORD)
                .body(TestDataBuilder.createUpdatedPostCommentJson()).when().put(url).then().statusCode(404)
                .body("message", equalTo("Comment not found"));
        authenticatedJsonRequest(commented.commenter().username(), PASSWORD)
                .body(TestDataBuilder.createPatchedPostCommentJson()).when().patch(url).then().statusCode(404)
                .body("message", equalTo("Comment not found"));
        authenticatedJsonRequest(commented.commenter().username(), PASSWORD).when().delete(url).then().statusCode(204);
    }

    @Test
    void testCommentOfPostWithoutAuthor_readableByOthersOnlyWhilePublished() {
        final var commented = createCommented();
        QuarkusTransaction.requiringNew()
                .run(() -> PostEntity.update("user = null where publicId = ?1", commented.postId()));

        for (final var path : new String[] { "/" + commented.commentId(), "/post/" + commented.postId(),
                "/search?query=" + commented.marker() }) {
            authenticatedJsonRequest(commented.commenter().username(), PASSWORD).when().get(ENDPOINT_URL + path).then()
                    .statusCode(200).body(containsString(commented.marker()));
        }

        authenticatedJsonRequest().body("{\"published\":false}").when().patch("/api/v1/posts/" + commented.postId())
                .then().statusCode(200);
        final var url = ENDPOINT_URL + "/" + commented.commentId();
        authenticatedJsonRequest(commented.commenter().username(), PASSWORD).when().get(url).then().statusCode(404);
        authenticatedRequest().when().get(url).then().statusCode(200).body(containsString(commented.marker()));
    }

    @Test
    void testCommentOfPublishedPost_readableByGuest() {
        final var commented = createCommented();

        authenticatedGuestRequest().when().get(ENDPOINT_URL + "/post/" + commented.postId()).then().statusCode(200)
                .body(containsString(commented.marker()));
    }

    @Test
    void testGetAllPostComments_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL);
    }

    @Test
    void testGetAllPostComments_authorized() {
        testAuthorizedGetWithJson(ENDPOINT_URL);
    }

    @Test
    void testGetCommentById_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7");
    }

    @Test
    @TestTransaction
    void testGetCommentById_authorizedWithExistingComment() {
        // Create a comment first to ensure it exists
        final String postId = createTestPost();
        final String commentId = createTestComment(postId);

        authenticatedRequest().when().get(ENDPOINT_URL + "/" + commentId).then().statusCode(200);
    }

    @Test
    void testGetCommentById_authorizedWithNonExistentComment() {
        testAuthorizedGetWithNonExistentResource(ENDPOINT_URL + "/999");
    }

    @Test
    void testGetCommentsByPost_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/post/01AN4Z07BY79KA1307SR9X4MV7");
    }

    @Test
    void testGetCommentsByPost_authorized() {
        testAuthorizedGetWithJson(ENDPOINT_URL + "/post/01AN4Z07BY79KA1307SR9X4MV7");
    }

    @Test
    void testCreateComment_unauthorized() {
        final String commentJson = TestDataBuilder.createDefaultPostCommentJson("1");
        testUnauthorizedPost(ENDPOINT_URL, commentJson);
    }

    @Test
    void testCreateComment_authorized() {
        final String postId = createTestPost();
        final String commentJson = TestDataBuilder.createDefaultPostCommentJson(Objects.requireNonNull(postId));
        testAuthorizedPostWithCreation(ENDPOINT_URL, commentJson);
    }

    @Test
    void testCreateComment_refusedWhereCommentsAreOff() {
        final String postJson = TestDataBuilder.createPostJson("Test Post", "Test content", true, false,
                "01AN4Z07BY79KA1307SR9X4MV7", Objects.requireNonNull(createTestCategory()));
        final String postId = authenticatedJsonRequest().body(postJson).when().post("/api/v1/posts").then()
                .statusCode(201).extract().path("publicId");
        final String commentJson = TestDataBuilder.createDefaultPostCommentJson(Objects.requireNonNull(postId));
        authenticatedJsonRequest().body(commentJson).when().post(ENDPOINT_URL).then().statusCode(422)
                .body("status", equalTo(422)).body("message", equalTo("Comments are not allowed on this post."));
    }

    @Test
    void testCreateComment_authorizedWithInsufficientRole() {
        final String postId = createTestPost();
        final String commentJson = TestDataBuilder.createDefaultPostCommentJson(Objects.requireNonNull(postId));
        testAuthorizedPostWithInsufficientRole(ENDPOINT_URL, commentJson);
    }

    @Test
    void testCreateComment_authorizedWithEmptyJson() {
        testAuthorizedPostWithValidationError(ENDPOINT_URL, createEmptyJson());
    }

    @Test
    void testCreateComment_authorizedWithInvalidJson() {
        testAuthorizedPostWithValidationError(ENDPOINT_URL, createInvalidJson());
    }

    @Test
    void testCreateComment_authorizedWithMalformedJson() {
        testAuthorizedPostWithSyntaxError(ENDPOINT_URL, createMalformedJson());
    }

    @Test
    void testUpdateComment_unauthorized() {
        final String commentJson = TestDataBuilder.createUpdatedPostCommentJson();
        testUnauthorizedPut(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7", commentJson);
    }

    @Test
    void testUpdateComment_authorized() {
        // First create a comment to update
        final String postId = createTestPost();
        final String commentId = createTestComment(postId);

        // Now update the comment
        final String updateCommentJson = TestDataBuilder.createUpdatedPostCommentJson();
        testAuthorizedPutWithJson(ENDPOINT_URL + "/" + commentId, updateCommentJson);
    }

    @Test
    void testPatchComment_unauthorized() {
        final String commentJson = TestDataBuilder.createPatchedPostCommentJson();
        testUnauthorizedPatch(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7", commentJson);
    }

    @Test
    void testPatchComment_authorized() {
        // First create a comment to patch
        final String postId = createTestPost();
        final String commentId = createTestComment(postId);

        // Now patch the comment
        final String patchCommentJson = TestDataBuilder.createPatchedPostCommentJson();
        testAuthorizedPatchWithJson(ENDPOINT_URL + "/" + commentId, patchCommentJson);
    }

    @Test
    void testDeleteComment_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7", "DELETE");
    }

    @Test
    void testDeleteComment_authorized() {
        final String postId = createTestPost();
        final String commentId = createTestComment(postId);
        authenticatedRequest().when().delete(ENDPOINT_URL + "/" + commentId).then().statusCode(204);
    }

    @Test
    void testGetCommentsByUser_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/user/01AN4Z07BY79KA1307SR9X4MV7");
    }

    @Test
    void testGetCommentsByUser_authorized() {
        testAuthorizedGetWithJson(ENDPOINT_URL + "/user/01AN4Z07BY79KA1307SR9X4MV7");
    }

    @Test
    void testGetRecentComments_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/recent");
    }

    @Test
    void testGetRecentComments_authorized() {
        testAuthorizedGetWithJson(ENDPOINT_URL + "/recent");
    }

    @Test
    void testSearchComments_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/search?query=test");
    }

    @Test
    void testSearchComments_authorized() {
        testAuthorizedSearchWithJson(ENDPOINT_URL + "/search");
    }

    @Test
    void testSearchComments_queryTooLong() {
        final String longQuery = "a".repeat(101);
        authenticatedRequest().when().get(ENDPOINT_URL + "/search?query=" + longQuery).then().statusCode(400);
    }

    @Test
    void testGetCommentsByDateRange_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/date-range?startDate=2024-01-01&endDate=2024-12-31");
    }

    @Test
    void testGetCommentsByDateRange_authorized() {
        testAuthorizedGetWithJson(ENDPOINT_URL + "/date-range?startDate=2024-01-01&endDate=2024-12-31");
    }

    @Test
    void testGetCommentsByDateRange_missingParams() {
        testAuthorizedGetWithJson(ENDPOINT_URL + "/date-range");
    }

    @Test
    void testDeleteComment_nonexistent() {
        authenticatedRequest().when().delete(ENDPOINT_URL + "/999999").then().statusCode(404);
    }
}

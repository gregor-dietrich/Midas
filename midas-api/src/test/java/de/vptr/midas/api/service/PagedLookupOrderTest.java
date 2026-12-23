package de.vptr.midas.api.service;

import static de.vptr.midas.api.util.ServiceTestUtil.setupTestCategory;
import static de.vptr.midas.api.util.ServiceTestUtil.setupTestUser;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import de.vptr.midas.api.dto.PostCommentDto;
import de.vptr.midas.api.dto.PostCommentResponseDto;
import de.vptr.midas.api.dto.PostResponseDto;
import de.vptr.midas.api.entity.PostEntity;
import de.vptr.midas.api.util.ServiceTestDataBuilder;
import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Pins the order of the lists midas-gui loads completely. The rows of a test are created in one transaction and so
 * share their {@code created}: sorted by that alone, a row could come on two pages or on none.
 */
@QuarkusTest
class PagedLookupOrderTest {

    private static final int PAGE_SIZE = 2;

    @Inject
    PostCommentService commentService;

    @Inject
    PostService postService;

    @Inject
    UserService userService;

    @Test
    @TestTransaction
    void commentsByPost_comeOldestFirst() {
        this.assertOldestFirst((post, page) -> this.commentService
                .findByPostPublicId(Objects.requireNonNull(post.publicId), page, PAGE_SIZE));
    }

    @Test
    @TestTransaction
    void commentsByUser_comeOldestFirst() {
        this.assertOldestFirst((post, page) -> this.commentService
                .findByUserPublicId(Objects.requireNonNull(post.userPublicId), page, PAGE_SIZE));
    }

    @Test
    @TestTransaction
    void postsByUser_comeNewestFirst() {
        this.assertNewestFirst((post, page) -> this.postService
                .findPublishedByUserPublicId(Objects.requireNonNull(post.userPublicId), page, PAGE_SIZE));
    }

    @Test
    @TestTransaction
    void postsByCategory_comeNewestFirst() {
        this.assertNewestFirst((post, page) -> this.postService
                .findByCategoryPublicId(Objects.requireNonNull(post.categoryPublicId), page, PAGE_SIZE));
    }

    /** The query that serves a category's posts to a caller without {@code admin:view}. */
    @Test
    @TestTransaction
    void publishedPostsByCategory_comeNewestFirst() {
        this.assertNewestFirst((post, page) -> this.postService.findPublishedPosts(post.categoryPublicId, null, null,
                null, page, PAGE_SIZE));
    }

    /** Pages over the comments of one post, before and after one of them is edited. */
    private void assertOldestFirst(final BiFunction<PostResponseDto, Integer, List<PostCommentResponseDto>> fetchPage) {
        final var post = this.createPosts(1).get(0);
        final String username = Objects.requireNonNull(post.username);
        final var comments = IntStream.range(0, 5)
                .mapToObj(i -> this.commentService.createComment(
                        ServiceTestDataBuilder.createUniquePostCommentDto("Comment " + i, post.publicId), username))
                .toList();
        assertEquals(1, comments.stream().map(comment -> comment.created).distinct().count());
        final var oldestFirst = comments.stream().map(comment -> comment.publicId).toList();

        assertEquals(oldestFirst,
                readPages(page -> fetchPage.apply(post, page)).map(comment -> comment.publicId).toList());

        final var edit = new PostCommentDto();
        edit.content = "Edited";
        this.commentService.updateComment(Objects.requireNonNull(oldestFirst.get(1)), edit, username);

        assertEquals(oldestFirst,
                readPages(page -> fetchPage.apply(post, page)).map(comment -> comment.publicId).toList(),
                "an edited comment keeps its place");
    }

    /** Pages over posts of which the last one written is dated back, so that it comes last despite its id. */
    private void assertNewestFirst(final BiFunction<PostResponseDto, Integer, List<PostResponseDto>> fetchPage) {
        final var posts = this.createPosts(6);
        final var created = Objects.requireNonNull(posts.get(0).created);
        assertTrue(posts.stream().allMatch(post -> created.equals(post.created)));
        final var ids = posts.stream().map(post -> post.publicId).toList();
        PostEntity.update("created = ?1 where publicId = ?2", created.minusDays(1), ids.get(5));

        assertEquals(List.of(ids.get(4), ids.get(3), ids.get(2), ids.get(1), ids.get(0), ids.get(5)),
                readPages(page -> fetchPage.apply(posts.get(0), page)).map(post -> post.publicId).toList());
    }

    /** Creates published posts of one new user in one new category. */
    private List<PostResponseDto> createPosts(final int count) {
        final String username = Objects.requireNonNull(setupTestUser(this.userService).username);
        final var category = setupTestCategory();
        return IntStream.range(0, count)
                .mapToObj(i -> this.postService.createPost(
                        ServiceTestDataBuilder.createPostDto("Post " + i, "content", true, true, category.publicId),
                        username))
                .toList();
    }

    /** Reads page after page up to the first empty one and returns the items in the order received. */
    private static <T> Stream<T> readPages(final IntFunction<List<T>> fetchPage) {
        return IntStream.iterate(0, page -> page + 1).mapToObj(fetchPage).takeWhile(page -> !page.isEmpty())
                .flatMap(List::stream);
    }
}

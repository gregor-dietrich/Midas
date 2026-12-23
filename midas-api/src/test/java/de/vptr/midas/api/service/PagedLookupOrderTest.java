package de.vptr.midas.api.service;

import static de.vptr.midas.api.util.ServiceTestUtil.setupTestCategory;
import static de.vptr.midas.api.util.ServiceTestUtil.setupTestUser;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import de.vptr.midas.api.dto.AccountDto;
import de.vptr.midas.api.dto.PostCommentDto;
import de.vptr.midas.api.dto.PostCommentResponseDto;
import de.vptr.midas.api.dto.PostResponseDto;
import de.vptr.midas.api.entity.AccountEntity;
import de.vptr.midas.api.entity.PaymentEntity;
import de.vptr.midas.api.entity.PostCommentEntity;
import de.vptr.midas.api.entity.PostEntity;
import de.vptr.midas.api.util.ServiceTestDataBuilder;
import de.vptr.midas.api.util.ServiceTestUtil;
import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Pins the order of paged lists. The rows of a test share their {@code created}, or payments their {@code date}: sorted
 * by that alone, or by nothing, a row could come on two pages or on none.
 */
@QuarkusTest
class PagedLookupOrderTest {

    private static final int PAGE_SIZE = 2;

    @Inject
    AccountAccessService accountAccessService;

    @Inject
    AccountService accountService;

    @Inject
    PageService pageService;

    @Inject
    PaymentService paymentService;

    @Inject
    PostCommentService commentService;

    @Inject
    PostService postService;

    @Inject
    UserGroupService groupService;

    @Inject
    UserService userService;

    @Test
    @TestTransaction
    void commentsByPost_comeOldestFirst() {
        this.assertOldestFirst((post, page) -> this.commentService.findByPostPublicId(
                Objects.requireNonNull(post.publicId), page, PAGE_SIZE, Objects.requireNonNull(post.username)));
    }

    @Test
    @TestTransaction
    void commentsByUser_comeOldestFirst() {
        this.assertOldestFirst((post, page) -> this.commentService.findByUserPublicId(
                Objects.requireNonNull(post.userPublicId), page, PAGE_SIZE, Objects.requireNonNull(post.username)));
    }

    @Test
    @TestTransaction
    void postsByUser_comeNewestFirst() {
        this.assertOnlyOwnNewestFirst((post, page) -> this.postService
                .findPublishedByUserPublicId(Objects.requireNonNull(post.userPublicId), page, PAGE_SIZE));
    }

    @Test
    @TestTransaction
    void postsByCategory_comeNewestFirst() {
        this.assertOnlyOwnNewestFirst((post, page) -> this.postService
                .findByCategoryPublicId(Objects.requireNonNull(post.categoryPublicId), page, PAGE_SIZE));
    }

    /** The query that serves a category's posts to a caller without {@code admin:view}. */
    @Test
    @TestTransaction
    void publishedPostsByCategory_comeNewestFirst() {
        this.assertOnlyOwnNewestFirst((post, page) -> this.postService.findPublishedPosts(post.categoryPublicId, null,
                null, null, page, PAGE_SIZE));
    }

    @Test
    @TestTransaction
    void allPosts_comeNewestFirst() {
        this.assertNewestFirst((post, page) -> this.postService.getAllPosts(page, PAGE_SIZE));
    }

    @Test
    @TestTransaction
    void allPublishedPosts_comeNewestFirst() {
        this.assertNewestFirst((post, page) -> this.postService.findPublishedPosts(page, PAGE_SIZE));
    }

    /** The query that serves a user's posts, unpublished ones included. */
    @Test
    @TestTransaction
    void allPostsByUser_comeNewestFirst() {
        this.assertOnlyOwnNewestFirst((post, page) -> this.postService
                .findByUserPublicId(Objects.requireNonNull(post.userPublicId), page, PAGE_SIZE));
    }

    @Test
    @TestTransaction
    void postSearches_comeNewestFirst() {
        final var posts = this.createPostsWithTies();
        final var username = Objects.requireNonNull(posts.get(0).username);

        final var expected = newestFirst(posts.stream().map(post -> post.publicId).toList());
        assertEquals(expected, this.postService.searchPosts(username).stream().map(post -> post.publicId).toList());
        assertEquals(expected,
                this.postService.searchPublishedPosts(username).stream().map(post -> post.publicId).toList());
    }

    @Test
    @TestTransaction
    void paymentSearch_comesNewestFirst() {
        final var account = createAccount();
        final var ids = this.createPayments(account);

        assertEquals(newestFirst(ids),
                this.paymentService.searchPayments(account.name).stream().map(payment -> payment.publicId).toList());
    }

    @Test
    @TestTransaction
    void allComments_comeNewestFirst() {
        final var post = this.createPosts(1).get(0);
        final String username = Objects.requireNonNull(post.username);
        final var ids = IntStream.range(0, 6)
                .mapToObj(i -> this.commentService.createComment(
                        ServiceTestDataBuilder.createUniquePostCommentDto("Comment " + i, post.publicId),
                        username).publicId)
                .toList();
        final PostCommentEntity last = PostCommentEntity.find("publicId", ids.get(5)).firstResult();
        PostCommentEntity.update("created = ?1 where publicId = ?2", Objects.requireNonNull(last.created).minusDays(1),
                ids.get(5));

        assertEquals(newestFirst(ids), readOwn(ids,
                page -> this.commentService.getAllComments(page, PAGE_SIZE, username), comment -> comment.publicId));
    }

    @Test
    @TestTransaction
    void allPayments_comeNewestFirst() {
        final var ids = this.createPayments(createAccount());

        assertEquals(newestFirst(ids),
                readOwn(ids, page -> this.paymentService.getAllPayments(page, PAGE_SIZE), payment -> payment.publicId));
    }

    @Test
    @TestTransaction
    void accountPayments_comeNewestFirst() {
        final var account = createAccount();
        final var ids = this.createPayments(account);
        this.createPayments(createAccount());

        assertEquals(newestFirst(ids),
                readPages(page -> this.accountAccessService.getAccountPayments(Objects.requireNonNull(account.publicId),
                        null, null, null, page, PAGE_SIZE)).map(payment -> payment.publicId).toList());
    }

    /** An unsorted query returns rows as they are stored, and an edit moves a row to the end. */
    @Test
    @TestTransaction
    void allAccounts_comeInIdOrder() {
        final var ids = IntStream.range(0, 5).mapToObj(i -> createAccount().publicId).toList();
        final var edit = new AccountDto();
        edit.name = ServiceTestUtil.createUniqueTestName("Edited Account");
        this.accountService.updateAccount(Objects.requireNonNull(ids.get(1)), edit);

        assertEquals(ids,
                readOwn(ids, page -> this.accountService.getAllAccounts(page, PAGE_SIZE), account -> account.publicId));
    }

    @Test
    @TestTransaction
    void allGroups_comeInIdOrder() {
        final var ids = IntStream.range(0, 5)
                .mapToObj(
                        i -> this.groupService.createGroup(ServiceTestDataBuilder.createUniqueUserGroupDto()).publicId)
                .toList();
        this.groupService.updateGroup(Objects.requireNonNull(ids.get(1)),
                ServiceTestDataBuilder.createUniqueUserGroupDto());

        assertEquals(ids,
                readOwn(ids, page -> this.groupService.getAllGroups(page, PAGE_SIZE), group -> group.publicId));
    }

    @Test
    @TestTransaction
    void allPages_comeInIdOrder() {
        final var ids = IntStream.range(0, 5)
                .mapToObj(i -> this.pageService.createPage(ServiceTestDataBuilder.createUniquePageDto()).publicId)
                .toList();
        this.pageService.updatePage(Objects.requireNonNull(ids.get(1)), ServiceTestDataBuilder.createUniquePageDto());

        assertEquals(ids, readOwn(ids, page -> this.pageService.getAllPages(page, PAGE_SIZE), page -> page.publicId));
    }

    /**
     * Pages over the comments of one post, before and after one of them is edited; one on another post must stay out.
     */
    private void assertOldestFirst(final BiFunction<PostResponseDto, Integer, List<PostCommentResponseDto>> fetchPage) {
        final var post = this.createPosts(1).get(0);
        final String username = Objects.requireNonNull(post.username);
        final var comments = IntStream.range(0, 5)
                .mapToObj(i -> this.commentService.createComment(
                        ServiceTestDataBuilder.createUniquePostCommentDto("Comment " + i, post.publicId), username))
                .toList();
        assertEquals(1, comments.stream().map(comment -> comment.created).distinct().count());
        final var foreign = this.createPosts(1).get(0);
        this.commentService.createComment(
                ServiceTestDataBuilder.createUniquePostCommentDto("Foreign", foreign.publicId),
                Objects.requireNonNull(foreign.username));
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

    /** For a list that holds other posts as well. */
    private void assertNewestFirst(final BiFunction<PostResponseDto, Integer, List<PostResponseDto>> fetchPage) {
        final var posts = this.createPostsWithTies();
        final var ids = posts.stream().map(post -> post.publicId).toList();

        assertEquals(newestFirst(ids),
                readOwn(ids, page -> fetchPage.apply(posts.get(0), page), post -> post.publicId));
    }

    /** For a list of one user's or one category's posts: a foreign one in it fails the test. */
    private void assertOnlyOwnNewestFirst(final BiFunction<PostResponseDto, Integer, List<PostResponseDto>> fetchPage) {
        final var posts = this.createPostsWithTies();
        this.createPosts(1);

        assertEquals(newestFirst(posts.stream().map(post -> post.publicId).toList()),
                readPages(page -> fetchPage.apply(posts.get(0), page)).map(post -> post.publicId).toList());
    }

    /** Creates six posts of which the last one written is dated back, so that it comes last despite its id. */
    private List<PostResponseDto> createPostsWithTies() {
        final var posts = this.createPosts(6);
        final var created = Objects.requireNonNull(posts.get(0).created);
        assertTrue(posts.stream().allMatch(post -> created.equals(post.created)));
        PostEntity.update("created = ?1 where publicId = ?2", created.minusDays(1), posts.get(5).publicId);
        // The database returns rows of equal rank as it finds them: an edit moves one, so that no test passes by luck.
        PostEntity.update("title = ?1 where publicId = ?2", "Edited", posts.get(1).publicId);
        return posts;
    }

    /** The order six rows come in, given in the order written, of which the last one is dated back. */
    private static List<String> newestFirst(final List<String> ids) {
        return List.of(ids.get(4), ids.get(3), ids.get(2), ids.get(1), ids.get(0), ids.get(5));
    }

    private static AccountEntity createAccount() {
        final var account = ServiceTestDataBuilder.createUniqueAccountEntity();
        account.persistAndFlush();
        return account;
    }

    /** Creates six payments into the account, the last one dated a day before the others. */
    private List<String> createPayments(final AccountEntity account) {
        final String username = Objects.requireNonNull(setupTestUser(this.userService).username);
        final var date = LocalDate.of(2026, 1, 15);
        final var ids = IntStream.range(0, 6).mapToObj(i -> this.paymentService.createPayment(
                ServiceTestDataBuilder.createPaymentDto(null, account.publicId, "Payment " + i, date, BigDecimal.ONE),
                username).publicId).toList();
        PaymentEntity.update("date = ?1 where publicId = ?2", date.minusDays(1), ids.get(5));
        return ids;
    }

    /** Reads all pages and keeps the rows of the test, since other rows are in the lists as well. */
    private static <T> List<String> readOwn(final List<String> ids, final IntFunction<List<T>> fetchPage,
            final Function<T, String> publicId) {
        return readPages(fetchPage).map(publicId).filter(ids::contains).toList();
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

package de.vptr.midas.api.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Objects;

import org.junit.jupiter.api.Test;

import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class EntityCoverageTest {

    @Test
    @TestTransaction
    void testAccountEntity() {
        final AccountEntity entity = new AccountEntity();
        entity.name = "Coverage Account " + System.currentTimeMillis();
        entity.persistAndFlush();

        assertNotNull(AccountEntity.findByName(entity.name));
        verifyEqualsHashCode(entity, new AccountEntity());

        entity.userAccountMetas = null;
        assertTrue(entity.getAssociatedUsers().isEmpty());
        entity.userAccountMetas = new ArrayList<>();
        assertTrue(entity.getAssociatedUsers().isEmpty());
    }

    @Test
    @TestTransaction
    void testUserEntity() {
        final UserEntity entity = new UserEntity();
        entity.username = "coverage_user_" + System.currentTimeMillis();
        entity.email = "coverage_" + System.currentTimeMillis() + "@example.com";
        entity.password = "password";
        entity.rank = UserRankEntity.findById(1L);
        entity.persistAndFlush();

        verifyEqualsHashCode(entity, new UserEntity());
    }

    @Test
    @TestTransaction
    void testPaymentEntity() {
        final AccountEntity account = new AccountEntity();
        account.name = "Payment Account " + System.currentTimeMillis();
        account.persistAndFlush();

        final PaymentEntity entity = new PaymentEntity();
        entity.amount = BigDecimal.TEN;
        entity.date = LocalDate.now(ZoneId.systemDefault());
        entity.comment = "Test";
        entity.targetAccount = account;
        entity.user = UserEntity.findById(1L);
        entity.persistAndFlush();

        verifyEqualsHashCode(entity, new PaymentEntity());

        entity.sourceAccount = null;
        entity.targetAccount = null;
        assertFalse(entity.hasLinkedAccount());
        entity.sourceAccount = account;
        assertTrue(entity.hasLinkedAccount());
        entity.sourceAccount = null;
        entity.targetAccount = account;
        assertTrue(entity.hasLinkedAccount());

        assertNotNull(PaymentEntity.findByUserId(1L));
        assertNotNull(PaymentEntity.findBySourceAccountId(Objects.requireNonNull(account.id)));
        assertNotNull(PaymentEntity.findByTargetAccountId(Objects.requireNonNull(account.id)));
        assertNotNull(PaymentEntity.findByDateRange(LocalDate.now(ZoneId.systemDefault()),
                LocalDate.now(ZoneId.systemDefault())));
        assertNotNull(PaymentEntity.findRecentPayments(5));
        assertNotNull(PaymentEntity.getTotalAmountByUser(1L));
    }

    @Test
    @TestTransaction
    void testUserGroupEntity() {
        final UserGroupEntity entity = new UserGroupEntity();
        entity.name = "Coverage Group " + System.currentTimeMillis();
        entity.persistAndFlush();

        assertNotNull(UserGroupEntity.findByName(entity.name));
        verifyEqualsHashCode(entity, new UserGroupEntity());

        entity.userGroupMetas = null;
        assertTrue(entity.getUsers().isEmpty());
        assertEquals(0, entity.getUserCount());

        entity.userGroupMetas = new ArrayList<>();
        final UserGroupMetaEntity meta = new UserGroupMetaEntity();
        meta.user = null;
        entity.userGroupMetas.add(meta);
        assertTrue(entity.getUsers().isEmpty());
        assertEquals(1, entity.getUserCount());
    }

    @Test
    @TestTransaction
    void testPageEntity() {
        final PageEntity entity = new PageEntity();
        entity.title = "Coverage Page";
        entity.content = "Content";
        entity.persistAndFlush();
        verifyEqualsHashCode(entity, new PageEntity());
    }

    @Test
    @TestTransaction
    void testPostEntity() {
        final PostEntity entity = new PostEntity();
        entity.title = "Coverage Post";
        entity.content = "Content";
        entity.persistAndFlush();
        verifyEqualsHashCode(entity, new PostEntity());
    }

    @Test
    @TestTransaction
    void testPostCategoryEntity() {
        final PostCategoryEntity entity = new PostCategoryEntity();
        entity.name = "Coverage Category";
        entity.persistAndFlush();
        verifyEqualsHashCode(entity, new PostCategoryEntity());

        assertNotNull(PostCategoryEntity.findByParentId(null));
        assertNotNull(PostCategoryEntity.findRootCategories());
    }

    @Test
    @TestTransaction
    void testPostCommentEntity() {
        final PostEntity post = new PostEntity();
        post.title = "Post for comment";
        post.content = "Content";
        post.persistAndFlush();

        final PostCommentEntity entity = new PostCommentEntity();
        entity.content = "Coverage Comment";
        entity.post = post;
        entity.user = UserEntity.findById(1L);
        entity.persistAndFlush();

        verifyEqualsHashCode(entity, new PostCommentEntity());
        assertNotNull(PostCommentEntity.findByPostId(Objects.requireNonNull(post.id)));
        assertNotNull(PostCommentEntity.findByUserId(1L));
        assertNotNull(PostCommentEntity.findRecentComments(5));
    }

    @Test
    @TestTransaction
    void testUserRankEntity() {
        final UserRankEntity entity = new UserRankEntity();
        entity.name = "Coverage Rank " + System.currentTimeMillis();
        entity.persistAndFlush();
        verifyEqualsHashCode(entity, new UserRankEntity());
    }

    @Test
    @TestTransaction
    void testUserAccountMetaEntity() {
        final UserEntity user = UserEntity.findById(1L);
        final AccountEntity account = new AccountEntity();
        account.name = "Meta Account " + System.currentTimeMillis();
        account.persistAndFlush();

        final UserAccountMetaEntity entity = new UserAccountMetaEntity();
        entity.user = user;
        entity.account = account;
        entity.isNegative = true;
        entity.persistAndFlush();
        verifyEqualsHashCode(entity, new UserAccountMetaEntity());
    }

    @Test
    @TestTransaction
    void testUserGroupMetaEntity() {
        final UserEntity user = UserEntity.findById(1L);
        final UserGroupEntity group = new UserGroupEntity();
        group.name = "Meta Group " + System.currentTimeMillis();
        group.persistAndFlush();

        final UserGroupMetaEntity entity = new UserGroupMetaEntity();
        entity.user = user;
        entity.group = group;
        entity.persistAndFlush();
        verifyEqualsHashCode(entity, new UserGroupMetaEntity());
    }

    @SuppressWarnings("EqualsNull")
    private void verifyEqualsHashCode(final BaseEntity entity, final BaseEntity other) {
        assertEquals(entity, entity);
        assertNotNull(entity);
        assertNotEquals(entity, new Object());

        final Long originalId = Objects.requireNonNull(entity.id);
        other.id = originalId;
        assertEquals(entity, other);
        assertEquals(entity.hashCode(), other.hashCode());

        // Test with different ID
        other.id = originalId + 1;
        assertNotEquals(entity, other);
    }
}

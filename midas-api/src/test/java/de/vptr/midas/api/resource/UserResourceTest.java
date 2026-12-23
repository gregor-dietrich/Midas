package de.vptr.midas.api.resource;

import static de.vptr.midas.api.util.TestDataBuilder.createDefaultUserUpdateJson;
import static de.vptr.midas.api.util.TestDataBuilder.createEmptyJson;
import static de.vptr.midas.api.util.TestDataBuilder.createInvalidJson;
import static de.vptr.midas.api.util.TestDataBuilder.createMalformedJson;
import static de.vptr.midas.api.util.TestDataBuilder.createUniqueUserJson;
import static de.vptr.midas.api.util.TestDataBuilder.createUniqueUserUpdateJson;
import static de.vptr.midas.api.util.TestDataBuilder.createUserJson;
import static de.vptr.midas.api.util.TestDataBuilder.createUserUpdateJson;
import static de.vptr.midas.api.util.TestUtil.authenticatedGuestJsonRequest;
import static de.vptr.midas.api.util.TestUtil.authenticatedGuestRequest;
import static de.vptr.midas.api.util.TestUtil.authenticatedJsonRequest;
import static de.vptr.midas.api.util.TestUtil.authenticatedRequest;
import static de.vptr.midas.api.util.TestUtil.generateUniqueEmail;
import static de.vptr.midas.api.util.TestUtil.generateUniqueUsername;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedGetWithExistingResource;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedGetWithNonExistentResource;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithCreation;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithInsufficientRole;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithSyntaxError;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithValidationError;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedSearchWithJson;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedAccess;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedDelete;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedPatch;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedPost;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedPut;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.vptr.midas.api.entity.UserEntity;
import de.vptr.midas.api.service.AdministratorGuard;
import de.vptr.midas.api.service.PrivilegeCeiling;
import de.vptr.midas.api.util.TestUtil;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@SuppressWarnings("PMD.TooManyMethods")
class UserResourceTest {
    private static final String ENDPOINT_URL = "/api/v1/users";
    private static final String ADMIN_ID = "01AN4Z07BY79KA1307SR9X4MV7";
    private static final String GUEST_RANK_ID = "01AN4Z07BY79KA1307SR9X4MV5";
    private static final String PASSWORD = "ValidPass123!";
    private static final String USERNAME_MESSAGE =
            "Username may contain only the letters a-z, digits, '.', '_' and '-'";

    /** Creates an activated user who can sign in with {@link #PASSWORD}, and returns the publicId. */
    private static String createActivatedUser(final String username) {
        return testAuthorizedPostWithCreation(ENDPOINT_URL,
                createUserJson(username, username + "@example.com", PASSWORD).replace("}", ",\"activated\":true}"))
                .extract().path("publicId");
    }

    @Test
    void testGetAllUsers_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL);
    }

    @Test
    void testGetAllUsers_authorizedWithSufficientRole() {
        // Test assumes user has appropriate role (user:delete or user:edit)
        authenticatedRequest().when().get(ENDPOINT_URL).then().statusCode(200);
    }

    @Test
    void testGetAllUsers_authorizedWithInsufficientRole() {
        authenticatedGuestRequest().when().get(ENDPOINT_URL).then().statusCode(403);
    }

    @Test
    void testGetCurrentUser_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/me");
    }

    @Test
    void testGetCurrentUser_authorized() {
        testAuthorizedGetWithExistingResource(ENDPOINT_URL + "/me");
    }

    @Test
    void testGetCurrentUser_returnsOwnRankWithoutItsUsageAndEditData() {
        authenticatedJsonRequest("moderator", "moderator").when().get(ENDPOINT_URL + "/me").then().statusCode(200)
                .body("rank.publicId", notNullValue()).body("rank.name", equalTo("Moderator"))
                .body("rank.adminView", equalTo(true)).body("rank.postCommentEdit", equalTo(true))
                .body("rank.userRankEdit", equalTo(false)).body("rank.usersCount", nullValue())
                .body("rank.created", nullValue()).body("rank.lastEdit", nullValue());
    }

    @Test
    void testGetCurrentUser_returnsGuestRankWithoutAdminView() {
        authenticatedGuestRequest().when().get(ENDPOINT_URL + "/me").then().statusCode(200).body("rank.adminView",
                equalTo(false));
    }

    @Test
    void testGetCurrentUser_doesNotOpenTheOwnRankEndpoint() {
        final String rankId = authenticatedJsonRequest("moderator", "moderator").when().get(ENDPOINT_URL + "/me").then()
                .statusCode(200).extract().path("rankPublicId");
        authenticatedJsonRequest("moderator", "moderator").when().get("/api/v1/user-ranks/" + rankId).then()
                .statusCode(403);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "/search?query=moderator" })
    void testUserLists_leaveOutTheRank(final String path) {
        authenticatedRequest().when().get(ENDPOINT_URL + path).then().statusCode(200).body("size()", greaterThan(0))
                .body("rank", everyItem(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(strings = { "/" + ADMIN_ID, "/username/moderator" })
    void testSingleUsers_leaveOutTheRank(final String path) {
        authenticatedRequest().when().get(ENDPOINT_URL + path).then().statusCode(200).body("rank", nullValue());
    }

    @Test
    void testCreateUser_unauthorized() {
        testUnauthorizedPost(ENDPOINT_URL, createUniqueUserJson());
    }

    @Test
    @TestTransaction
    void testCreateUser_authorizedWithSufficientRole() {
        testAuthorizedPostWithCreation(ENDPOINT_URL, createUniqueUserJson());
    }

    @Test
    @TestTransaction
    void testCreateUser_authorizedWithInsufficientRole() {
        testAuthorizedPostWithInsufficientRole(ENDPOINT_URL, createUniqueUserJson());
    }

    @Test
    void testCreateUser_authorizedWithEmptyJson() {
        testAuthorizedPostWithValidationError(ENDPOINT_URL, createEmptyJson());
    }

    @Test
    void testCreateUser_authorizedWithInvalidJson() {
        testAuthorizedPostWithValidationError(ENDPOINT_URL, createInvalidJson());
    }

    @Test
    void testCreateUser_authorizedWithMalformedJson() {
        testAuthorizedPostWithSyntaxError(ENDPOINT_URL, createMalformedJson());
    }

    @Test
    void testCreateUser_authorizedWithShortPassword() {
        testAuthorizedPostWithValidationError(ENDPOINT_URL,
                createUserJson("shortpassworduser", "shortpassword@example.com", "12345"));
    }

    /** bcrypt uses only 72 bytes, so bean validation must reject a longer password before hashing does (#33). */
    @Test
    void testCreateUser_authorizedWithPasswordOver72Characters() {
        testAuthorizedPostWithValidationError(ENDPOINT_URL,
                createUserJson("longpassworduser", "longpassword@example.com", "Aa1!" + "x".repeat(69)))
                .body("message", containsString("between 8 and 72 characters"));
    }

    /** Only creating a user requires a password; a PUT without one keeps the current password. */
    @Test
    void testCreateUser_requiresPassword() {
        testAuthorizedPostWithValidationError(ENDPOINT_URL,
                createUserUpdateJson(generateUniqueUsername("nopassword"), generateUniqueEmail("nopassword")))
                .body("message", equalTo("Password is required"));
        testAuthorizedPostWithValidationError(ENDPOINT_URL,
                createUserJson(generateUniqueUsername("nopassword"), generateUniqueEmail("nopassword"), ""))
                .body("message", containsString("Password is required"));
    }

    /**
     * Only ASCII letters, digits, '.', '_' and '-': no colon, at which Basic Auth splits the credentials (#55), and no
     * lookalike letter of another script or invisible character (#82).
     */
    @ParameterizedTest
    @ValueSource(strings = { "colon:user", "größe", "blank\u3164name", "trailing " }) // U+3164: Hangul filler
    void testRefusedUsername(final String username) {
        final String body = createUserJson(username, generateUniqueEmail("refused"), PASSWORD);
        testAuthorizedPostWithValidationError(ENDPOINT_URL, body).body("message", equalTo(USERNAME_MESSAGE));
        final String user = ENDPOINT_URL + "/" + createActivatedUser(generateUniqueUsername("refused"));
        for (final String method : List.of("PUT", "PATCH")) {
            authenticatedJsonRequest().body(body).when().request(method, user).then().statusCode(422).body("message",
                    equalTo(USERNAME_MESSAGE));
        }
    }

    @Test
    void testUsernameCaseIsIgnored() {
        final String username = generateUniqueUsername("MixedCase");
        final String stored = username.toLowerCase(Locale.ROOT);
        final String userId = createActivatedUser(username);
        testAuthorizedGetWithExistingResource(ENDPOINT_URL + "/" + userId).body("username", equalTo(stored));

        // Another spelling is the same name: taken for others
        testAuthorizedPostWithValidationError(ENDPOINT_URL,
                createUserJson(stored, generateUniqueEmail("mixedcase"), PASSWORD))
                .body("message", containsString("already taken"));
        final String other = createActivatedUser(generateUniqueUsername("other"));
        final String clash = createUserJson(username, generateUniqueEmail("mixedcase"), PASSWORD);
        for (final String method : List.of("PUT", "PATCH")) {
            authenticatedJsonRequest().body(clash).when().request(method, ENDPOINT_URL + "/" + other).then()
                    .statusCode(422).body("message", containsString("already exists"));
        }

        // Sign-in and lookup accept any spelling
        final String upperCase = username.toUpperCase(Locale.ROOT);
        authenticatedJsonRequest(upperCase, PASSWORD).when().get(ENDPOINT_URL + "/me").then().statusCode(200)
                .body("username", equalTo(stored));
        testAuthorizedGetWithExistingResource(ENDPOINT_URL + "/username/" + upperCase).body("publicId",
                equalTo(userId));
    }

    @ParameterizedTest
    @ValueSource(strings = { "PUT", "PATCH" })
    void testChangedUsernameIsStoredInLowerCase(final String method) {
        final String user = ENDPOINT_URL + "/" + createActivatedUser(generateUniqueUsername("rename"));
        final String username = generateUniqueUsername("Renamed");
        for (final String spelling : List.of(username, username.toUpperCase(Locale.ROOT))) {
            authenticatedJsonRequest().body(createUserUpdateJson(spelling, generateUniqueEmail("rename"))).when()
                    .request(method, user).then().statusCode(200)
                    .body("username", equalTo(username.toLowerCase(Locale.ROOT)));
        }
    }

    @Test
    void testGetUserByUsername_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/username/admin");
    }

    @Test
    void testGetUserByUsername_authorizedWithExistingUser() {
        testAuthorizedGetWithExistingResource(ENDPOINT_URL + "/username/admin");
    }

    @Test
    void testGetUserByUsername_authorizedWithNonExistentUser() {
        testAuthorizedGetWithNonExistentResource(ENDPOINT_URL + "/username/nonexistent_user");
    }

    @Test
    void testGetUserByUsername_authorizedWithInsufficientRole() {
        authenticatedGuestRequest().when().get(ENDPOINT_URL + "/username/admin").then().statusCode(403);
    }

    @Test
    void testGetUserByEmail_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/email?email=admin@example.com");
    }

    @Test
    void testGetUserByEmail_authorizedWithNonExistentEmail() {
        testAuthorizedGetWithNonExistentResource(ENDPOINT_URL + "/email?email=nonexistent@example.com");
    }

    @Test
    void testGetUserByEmail_authorizedWithInsufficientRole() {
        authenticatedGuestRequest().when().get(ENDPOINT_URL + "/email?email=admin@example.com").then().statusCode(403);
    }

    @Test
    void testGetUserById_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7");
    }

    @Test
    void testGetUserById_authorizedWithExistingUser() {
        testAuthorizedGetWithExistingResource(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7");
    }

    @Test
    void testGetUserById_authorizedWithNonExistentUser() {
        testAuthorizedGetWithNonExistentResource(ENDPOINT_URL + "/999");
    }

    @Test
    void testGetUserById_authorizedWithInsufficientRole() {
        authenticatedGuestRequest().when().get(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7").then().statusCode(403);
    }

    @Test
    void testUpdateUser_unauthorized() {
        testUnauthorizedPut(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7", createDefaultUserUpdateJson());
    }

    @Test
    void testUpdateUser_authorizedWithInsufficientRole() {
        authenticatedGuestJsonRequest().body(createDefaultUserUpdateJson()).when()
                .put(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7").then().statusCode(403);
    }

    @Test
    void testUpdateUser_authorized() {
        final String userId = authenticatedJsonRequest().body(createUniqueUserJson()).when().post(ENDPOINT_URL).then()
                .statusCode(201).extract().path("publicId");
        authenticatedJsonRequest().body(createUniqueUserJson()).when().put(ENDPOINT_URL + "/" + userId).then()
                .statusCode(200);
    }

    @Test
    void testPatchUser_unauthorized() {
        testUnauthorizedPatch(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7", createDefaultUserUpdateJson());
    }

    @Test
    void testPatchUser_authorizedWithInsufficientRole() {
        authenticatedGuestJsonRequest().body(createDefaultUserUpdateJson()).when()
                .patch(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7").then().statusCode(403);
    }

    @Test
    void testPatchUser_authorized() {
        final String userId = authenticatedJsonRequest().body(createUniqueUserJson()).when().post(ENDPOINT_URL).then()
                .statusCode(201).extract().path("publicId");
        authenticatedJsonRequest().body(createUniqueUserUpdateJson()).when().patch(ENDPOINT_URL + "/" + userId).then()
                .statusCode(200);
    }

    @Test
    void testDeleteUser_unauthorized() {
        testUnauthorizedDelete(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7");
    }

    @Test
    void testDeleteUser_authorizedWithInsufficientRole() {
        authenticatedGuestRequest().when().delete(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV7").then().statusCode(403);
    }

    @Test
    void testDeleteUser_authorized() {
        final String userId = authenticatedJsonRequest().body(createUniqueUserJson()).when().post(ENDPOINT_URL).then()
                .statusCode(201).extract().path("publicId");
        authenticatedRequest().when().delete(ENDPOINT_URL + "/" + userId).then().statusCode(204);
    }

    @Test
    void testSearchUsers_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/search?query=test");
    }

    @Test
    void testSearchUsers_authorizedWithInsufficientRole() {
        authenticatedGuestRequest().when().get(ENDPOINT_URL + "/search?query=test").then().statusCode(403);
    }

    @Test
    void testSearchUsers_authorized() {
        testAuthorizedSearchWithJson(ENDPOINT_URL + "/search");
    }

    @Test
    void testUserResource_Additional404Checks() {
        authenticatedRequest().when().get(ENDPOINT_URL + "/999999").then().statusCode(404);
        authenticatedRequest().when().get(ENDPOINT_URL + "/username/nonexistent-" + TestUtil.generateUniqueSuffix())
                .then().statusCode(404);
        authenticatedRequest().when()
                .get(ENDPOINT_URL + "/email?email=nonexistent-" + TestUtil.generateUniqueSuffix() + "@example.com")
                .then().statusCode(404);
        authenticatedRequest().when().delete(ENDPOINT_URL + "/999999").then().statusCode(404);
        authenticatedRequest().contentType("application/json").body(createUniqueUserJson()).when()
                .put(ENDPOINT_URL + "/999999").then().statusCode(404);
        authenticatedRequest().contentType("application/json").body("{\"username\":\"new\"}").when()
                .patch(ENDPOINT_URL + "/999999").then().statusCode(404);
    }

    @Test
    void testGetUserByEmail_authorizedWithExistingEmail() {
        final String email = "findme_" + TestUtil.generateUniqueSuffix() + "@example.com";
        final String jsonBody = createUserJson("findme_" + TestUtil.generateUniqueSuffix(), email, PASSWORD);
        authenticatedJsonRequest().body(jsonBody).when().post(ENDPOINT_URL).then().statusCode(201);

        testAuthorizedGetWithExistingResource(ENDPOINT_URL + "/email?email=" + email);
    }

    @Test
    void testChangePassword_rejectsNewPasswordOver72Characters() {
        final String jsonBody = "{\"currentPassword\":\"irrelevant\",\"newPassword\":\"Aa1!" + "x".repeat(69) + "\"}";
        authenticatedJsonRequest().body(jsonBody).when().post(ENDPOINT_URL + "/me/password").then().statusCode(422)
                .body("message", containsString("between 8 and 72 characters"));
    }

    /** A patch is not validated as a whole, but a password in it must still meet the rules. */
    @Test
    void testPatchUser_validatesPassword() {
        final String userId = authenticatedJsonRequest().body(createUniqueUserJson()).when().post(ENDPOINT_URL).then()
                .statusCode(201).extract().path("publicId");
        authenticatedJsonRequest().body("{\"password\":\"a\"}").when().patch(ENDPOINT_URL + "/" + userId).then()
                .statusCode(422).body("message", containsString("between 8 and 72 characters"));
    }

    /** A patch is not validated as a whole, but an email in it must still meet the rules (#81). */
    @Test
    void testPatchUser_validatesEmail() {
        final String username = generateUniqueUsername("patchemail");
        final String user = ENDPOINT_URL + "/" + createActivatedUser(username);
        // 256 characters, and well-formed but for its length
        final String tooLong = "a".repeat(20) + "@" + ("b".repeat(55) + ".").repeat(4) + "example.com";
        authenticatedJsonRequest().body("{\"email\":\"" + tooLong + "\"}").when().patch(user).then().statusCode(422)
                .body("message", equalTo("Email must not exceed 255 characters"));
        authenticatedJsonRequest().body("{\"email\":\"not-an-email\"}").when().patch(user).then().statusCode(422)
                .body("message", equalTo("Email must be valid"));
        testAuthorizedGetWithExistingResource(user).body("email", equalTo(username + "@example.com"));

        authenticatedJsonRequest().body("{\"email\":\"\"}").when().patch(user).then().statusCode(200).body("email",
                nullValue());
    }

    /** A PUT without a password keeps the current one; a password in it must still meet the rules. */
    @Test
    void testUpdateUser_withoutPasswordKeepsIt() {
        final String username = generateUniqueUsername("keep");
        final String user = ENDPOINT_URL + "/" + createActivatedUser(username);
        final String email = generateUniqueEmail("keep");
        final String omitted = createUserUpdateJson(username, email).replace("}", ",\"activated\":true}");
        for (final String body : List.of(omitted, omitted.replace("}", ",\"password\":null}"))) {
            authenticatedJsonRequest().body(body).when().put(user).then().statusCode(200).body("email", equalTo(email));
            authenticatedJsonRequest(username, PASSWORD).when().get(ENDPOINT_URL + "/me").then().statusCode(200);
        }

        for (final String password : List.of("", "weakpassword")) {
            authenticatedJsonRequest().body(createUserJson(username, email, password)).when().put(user).then()
                    .statusCode(422).body("message", containsString("Password must"));
        }
        authenticatedJsonRequest(username, PASSWORD).when().get(ENDPOINT_URL + "/me").then().statusCode(200);
    }

    /** A patch is not validated as a whole, but a username in it must still meet the rules (#55). */
    @Test
    void testPatchUser_validatesUsername() {
        final String userId = authenticatedJsonRequest().body(createUniqueUserJson()).when().post(ENDPOINT_URL).then()
                .statusCode(201).extract().path("publicId");
        authenticatedJsonRequest().body("{\"username\":\"ab\"}").when().patch(ENDPOINT_URL + "/" + userId).then()
                .statusCode(422).body("message", containsString("between 3 and 50 characters"));
        authenticatedJsonRequest().body("{\"username\":\"   \"}").when().patch(ENDPOINT_URL + "/" + userId).then()
                .statusCode(422).body("message", containsString("Username is required"));
    }

    @Test
    void testChangePassword_authorized() {
        // Create a temporary user to avoid breaking admin auth for other tests
        final String username = generateUniqueUsername("pwchange");
        createActivatedUser(username);

        final String jsonBody = "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"NewPass456!\"}";
        TestUtil.given().auth().preemptive().basic(username, PASSWORD).contentType("application/json").body(jsonBody)
                .when().post(ENDPOINT_URL + "/me/password").then().statusCode(200);
    }

    @Test
    void testChangePassword_wrongCurrentPassword_isNotAuthFailure() {
        final String username = generateUniqueUsername("pwwrong");
        createActivatedUser(username);

        final String jsonBody = "{\"currentPassword\":\"WrongPass789!\",\"newPassword\":\"NewPass456!\"}";
        TestUtil.given().auth().preemptive().basic(username, PASSWORD).contentType("application/json").body(jsonBody)
                .when().post(ENDPOINT_URL + "/me/password").then().statusCode(422)
                .body("message", equalTo("Invalid current password"));
    }

    @Test
    void testChangePassword_unauthorized() {
        testUnauthorizedPost(ENDPOINT_URL + "/me/password", "{}");
    }

    @Test
    void testUpdateUser_enforcesFieldPermissions() {
        final String userId = authenticatedJsonRequest().body(createUniqueUserJson()).when().post(ENDPOINT_URL).then()
                .statusCode(201).extract().path("publicId");

        // 1. Admin can update everything; the Guest rank keeps the user below the limited editor's ceiling
        final String updateJson = createUniqueUserUpdateJson().replace("}",
                ",\"password\":\"" + PASSWORD + "\",\"rankPublicId\":\"" + GUEST_RANK_ID + "\",\"banned\":true}");
        authenticatedJsonRequest().body(updateJson).when().put(ENDPOINT_URL + "/" + userId).then().statusCode(200)
                .body("rankPublicId", equalTo(GUEST_RANK_ID)).body("banned", equalTo(true));

        // 2. Create a user with user:edit but WITHOUT user-rank:edit and WITHOUT admin:view
        final String rankId = authenticatedJsonRequest().body("{\"name\":\"Limited Editor\",\"userEdit\":true}").when()
                .post("/api/v1/user-ranks").then().statusCode(201).extract().path("publicId");
        final String username = generateUniqueUsername("editor");
        authenticatedJsonRequest()
                .body(createUserJson(username, generateUniqueEmail("editor"), PASSWORD).replace("}",
                        ",\"rankPublicId\":\"" + rankId + "\",\"activated\":true}"))
                .when().post(ENDPOINT_URL).then().statusCode(201);

        // Try updating protected fields as limited editor
        final String limitedUpdateJson = "{\"username\":\"" + username + "-mod\",\"password\":\"" + PASSWORD
                + "\",\"rankPublicId\":\"01AN4Z07BY79KA1307SR9X4MV3\",\"banned\":false}";
        TestUtil.given().auth().preemptive().basic(username, PASSWORD).contentType("application/json")
                .body(limitedUpdateJson).when().put(ENDPOINT_URL + "/" + userId).then().statusCode(200)
                // Still banned/rank from previous admin update
                .body("rankPublicId", equalTo(GUEST_RANK_ID)).body("banned", equalTo(true));
        TestUtil.authenticatedJsonRequest(username, PASSWORD)
                .body("{\"rankPublicId\":\"01AN4Z07BY79KA1307SR9X4MV3\",\"banned\":false}").when()
                .patch(ENDPOINT_URL + "/" + userId).then().statusCode(200).body("rankPublicId", equalTo(GUEST_RANK_ID))
                .body("banned", equalTo(true));

        // 3. The limited editor cannot replace a user whose rank holds permissions its own rank lacks
        TestUtil.authenticatedJsonRequest(username, PASSWORD).body(limitedUpdateJson).when()
                .put(ENDPOINT_URL + "/" + ADMIN_ID).then().statusCode(403)
                .body("message", equalTo(PrivilegeCeiling.MANAGE_USER_MESSAGE));
    }

    @Test
    void testLastActiveAdministrator_cannotBeBannedOrDeleted() {
        // Deactivate every other user for the test, so that the demo admin is the last active administrator
        final List<Long> others = QuarkusTransaction.requiringNew().call(() -> {
            final List<Long> ids = UserEntity.<UserEntity>find("activated = true AND publicId <> ?1", ADMIN_ID).stream()
                    .map(user -> user.id).toList();
            UserEntity.update("activated = false WHERE activated = true AND publicId <> ?1", ADMIN_ID);
            return ids;
        });
        try {
            authenticatedJsonRequest().body("{\"banned\":true}").when().patch(ENDPOINT_URL + "/" + ADMIN_ID).then()
                    .statusCode(422).body("message", equalTo(AdministratorGuard.LAST_ADMINISTRATOR_MESSAGE));
            authenticatedRequest().when().delete(ENDPOINT_URL + "/" + ADMIN_ID).then().statusCode(422).body("message",
                    equalTo(AdministratorGuard.LAST_ADMINISTRATOR_MESSAGE));
        } finally {
            QuarkusTransaction.requiringNew().run(() -> {
                UserEntity.update("banned = false, activated = true WHERE publicId = ?1", ADMIN_ID);
                if (!others.isEmpty()) {
                    UserEntity.update("activated = true WHERE id IN ?1", others);
                }
            });
        }
        testAuthorizedGetWithExistingResource(ENDPOINT_URL + "/" + ADMIN_ID);
    }

}

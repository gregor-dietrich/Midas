package de.vptr.midas.api.resource;

import static de.vptr.midas.api.util.TestDataBuilder.createDefaultPostCategoryJson;
import static de.vptr.midas.api.util.TestDataBuilder.createEmptyJson;
import static de.vptr.midas.api.util.TestDataBuilder.createInvalidJson;
import static de.vptr.midas.api.util.TestDataBuilder.createMalformedJson;
import static de.vptr.midas.api.util.TestDataBuilder.createUpdatedPostCategoryJson;
import static de.vptr.midas.api.util.TestUtil.authenticatedGuestJsonRequest;
import static de.vptr.midas.api.util.TestUtil.authenticatedGuestRequest;
import static de.vptr.midas.api.util.TestUtil.authenticatedJsonRequest;
import static de.vptr.midas.api.util.TestUtil.authenticatedRequest;
import static de.vptr.midas.api.util.TestUtil.createTestCategory;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedGetWithExistingResourceAndJson;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedGetWithJson;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedGetWithNonExistentResource;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithCreation;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithInsufficientRole;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithSyntaxError;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedPostWithValidationError;
import static de.vptr.midas.api.util.TestUtil.testAuthorizedSearchWithJson;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedAccess;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedDelete;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedPost;
import static de.vptr.midas.api.util.TestUtil.testUnauthorizedPut;
import static org.hamcrest.Matchers.equalTo;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class PostCategoryResourceTest {
    private static final String ENDPOINT_URL = "/api/v1/categories";

    @Test
    void testGetAllPostCategories_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL);
    }

    @Test
    void testGetAllPostCategories_authorized() {
        testAuthorizedGetWithJson(ENDPOINT_URL);
    }

    @Test
    void testGetRootCategories_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/root");
    }

    @Test
    void testGetRootCategories_authorized() {
        testAuthorizedGetWithJson(ENDPOINT_URL + "/root");
    }

    @Test
    void testGetCategoryById_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV5");
    }

    @Test
    void testGetCategoryById_authorizedWithExistingCategory() {
        final String id = createTestCategory();
        testAuthorizedGetWithExistingResourceAndJson(ENDPOINT_URL + "/" + id);
    }

    @Test
    void testGetCategoryById_authorizedWithNonExistentCategory() {
        testAuthorizedGetWithNonExistentResource(ENDPOINT_URL + "/999");
    }

    @Test
    void testGetCategoriesByParent_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/parent/01AN4Z07BY79KA1307SR9X4MV5");
    }

    @Test
    void testGetCategoriesByParent_authorized() {
        final String parentId = createTestCategory();
        authenticatedJsonRequest().body("{\"name\":\"Child Category\",\"parentPublicId\":\"" + parentId + "\"}").when()
                .post(ENDPOINT_URL).then().statusCode(201);
        testAuthorizedGetWithJson(ENDPOINT_URL + "/parent/" + parentId);
    }

    @Test
    void testCreateCategory_unauthorized() {
        testUnauthorizedPost(ENDPOINT_URL, createDefaultPostCategoryJson());
    }

    @Test
    void testCreateCategory_authorizedWithSufficientRole() {
        testAuthorizedPostWithCreation(ENDPOINT_URL, createDefaultPostCategoryJson());
    }

    @Test
    void testCreateCategory_authorizedWithInsufficientRole() {
        testAuthorizedPostWithInsufficientRole(ENDPOINT_URL, createDefaultPostCategoryJson());
    }

    @Test
    void testCreateCategory_authorizedWithEmptyJson() {
        testAuthorizedPostWithValidationError(ENDPOINT_URL, createEmptyJson());
    }

    @Test
    void testCreateCategory_authorizedWithInvalidJson() {
        testAuthorizedPostWithValidationError(ENDPOINT_URL, createInvalidJson());
    }

    @Test
    void testCreateCategory_authorizedWithMalformedJson() {
        testAuthorizedPostWithSyntaxError(ENDPOINT_URL, createMalformedJson());
    }

    @Test
    void testCreateCategory_refusesMissingParent() {
        authenticatedJsonRequest().body("{\"name\":\"Child\",\"parentPublicId\":\"01AN4Z07BY79KA1307SR9X4MV5\"}").when()
                .post(ENDPOINT_URL).then().statusCode(422).body("message", equalTo("Parent category not found"));
    }

    @Test
    void testPatchCategory_refusesDescendantAsParent() {
        final String parentId = createTestCategory();
        final String childId =
                authenticatedJsonRequest().body("{\"name\":\"Child\",\"parentPublicId\":\"" + parentId + "\"}").when()
                        .post(ENDPOINT_URL).then().statusCode(201).extract().path("publicId");
        authenticatedJsonRequest().body("{\"parentPublicId\":\"" + childId + "\"}").when()
                .patch(ENDPOINT_URL + "/" + parentId).then().statusCode(422)
                .body("message", equalTo("Cannot set parent to a descendant category"));
    }

    @Test
    void testUpdateCategory_unauthorized() {
        testUnauthorizedPut(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV5", createUpdatedPostCategoryJson());
    }

    @Test
    void testUpdateCategory_authorizedWithInsufficientRole() {
        authenticatedGuestJsonRequest().body(createUpdatedPostCategoryJson()).when()
                .put(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV5").then().statusCode(403);
    }

    @Test
    void testUpdateCategory_authorized() {
        final String categoryId = createTestCategory();
        authenticatedJsonRequest().body(createUpdatedPostCategoryJson()).when().put(ENDPOINT_URL + "/" + categoryId)
                .then().statusCode(200);
    }

    @Test
    void testPatchCategory_unauthorized() {
        testUnauthorizedPut(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV5", createUpdatedPostCategoryJson());
    }

    @Test
    void testPatchCategory_authorizedWithInsufficientRole() {
        authenticatedGuestJsonRequest().body(createUpdatedPostCategoryJson()).when()
                .patch(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV5").then().statusCode(403);
    }

    @Test
    void testPatchCategory_authorized() {
        final String categoryId = createTestCategory();
        authenticatedJsonRequest().body(createUpdatedPostCategoryJson()).when().patch(ENDPOINT_URL + "/" + categoryId)
                .then().statusCode(200);
    }

    @Test
    void testDeleteCategory_unauthorized() {
        testUnauthorizedDelete(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV5");
    }

    @Test
    void testDeleteCategory_authorizedWithInsufficientRole() {
        authenticatedGuestRequest().when().delete(ENDPOINT_URL + "/01AN4Z07BY79KA1307SR9X4MV5").then().statusCode(403);
    }

    @Test
    void testDeleteCategory_authorized() {
        final String categoryId = createTestCategory();
        authenticatedRequest().when().delete(ENDPOINT_URL + "/" + categoryId).then().statusCode(204);
    }

    @Test
    void testDeleteCategory_authorizedWithNonExistentCategory() {
        authenticatedRequest().when().delete(ENDPOINT_URL + "/99999").then().statusCode(404);
    }

    @Test
    void testSearchCategories_unauthorized() {
        testUnauthorizedAccess(ENDPOINT_URL + "/search?query=test");
    }

    @Test
    void testSearchCategories_authorizedWithInsufficientRole() {
        authenticatedGuestRequest().when().get(ENDPOINT_URL + "/search?query=test").then().statusCode(403);
    }

    @Test
    void testSearchCategories_authorized() {
        testAuthorizedSearchWithJson(ENDPOINT_URL + "/search");
    }
}

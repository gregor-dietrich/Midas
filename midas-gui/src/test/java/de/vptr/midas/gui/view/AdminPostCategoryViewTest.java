package de.vptr.midas.gui.view;

import static de.vptr.midas.gui.util.UiTestUtil.findComponent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.vaadin.flow.component.textfield.TextField;

import de.vptr.midas.gui.component.button.SearchButton;
import de.vptr.midas.gui.dto.PostCategoryResponseDto;
import de.vptr.midas.gui.service.PostCategoryService;
import de.vptr.midas.gui.util.MockDataUtil;
import de.vptr.midas.gui.util.NotificationUtil;

@SuppressWarnings("UnnecessaryAssignment")
class AdminPostCategoryViewTest extends AbstractUiTestBase {

    private static final List<PostCategoryResponseDto> ROOTS =
            List.of(MockDataUtil.createPostCategoryResponseDto("c2", "Root", "", 0, 0, true));

    private final PostCategoryService categoryService = mock(PostCategoryService.class);
    private final ArgumentCaptor<Consumer<List<PostCategoryResponseDto>>> loaded = ArgumentCaptor.captor();

    @Test
    void deleteCategory_shouldRefuse_whenCategoryHasChildren() throws Exception {
        this.delete(category(1));

        verify(this.categoryService, never()).deleteCategory("c1");
        this.notificationMock.verify(() -> NotificationUtil
                .showError("Cannot delete category with subcategories. Please delete or move subcategories first."));
    }

    @Test
    void deleteCategory_shouldDelete_whenCategoryHasNoChildren() throws Exception {
        this.delete(category(0));

        verify(this.categoryService).deleteCategory("c1");
        this.notificationMock.verify(() -> NotificationUtil.showSuccess("Category deleted successfully"));
    }

    @Test
    void clearingTheSearch_shouldOutdateTheRunningSearch_butKeepTheRunningLoad() {
        final var view = this.openWithoutAnswers();
        final var field = findComponent(view, TextField.class, ignore -> true);

        view.loadCategoriesAsync();
        field.setValue("typed");
        field.clear();
        this.loaded.getAllValues().get(0).accept(ROOTS);

        assertThat(rootCategories(view)).hasSize(1);

        field.setValue("typed");
        findComponent(view, SearchButton.class, ignore -> true).click();
        field.clear();
        this.loaded.getAllValues().get(1).accept(List.of());

        assertThat(rootCategories(view)).hasSize(1);
    }

    @Test
    void lateTree_shouldNotReplaceTheSearchResult_butShowOnceItIsCleared() {
        final var view = this.openWithoutAnswers();
        final var field = findComponent(view, TextField.class, ignore -> true);
        view.loadCategoriesAsync();
        field.setValue("typed");
        findComponent(view, SearchButton.class, ignore -> true).click();

        this.loaded.getAllValues().get(1).accept(List.of());
        this.loaded.getAllValues().get(0).accept(ROOTS);

        assertThat(rootCategories(view)).isEmpty();
        field.clear();
        assertThat(rootCategories(view)).hasSize(1);
    }

    /** The test answers the view's loads itself, through {@link #loaded}. */
    private AdminPostCategoryView openWithoutAnswers() {
        final var view = spy(new AdminPostCategoryView());
        view.categoryService = this.categoryService;
        doNothing().when(view).loadDataAsync(any(), this.loaded.capture(), any(), anyInt());
        view.buildUi();
        return view;
    }

    private static List<PostCategoryResponseDto> rootCategories(final AdminPostCategoryView view) {
        return Objects.requireNonNull(view.treeGrid).getTreeData().getRootItems();
    }

    private static PostCategoryResponseDto category(final int children) {
        return MockDataUtil.createPostCategoryResponseDto("c1", "Hardware", "Topics", children, 0, false);
    }

    /** Deletes while the view's category list is not loaded. */
    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private void delete(final PostCategoryResponseDto category) throws Exception {
        final var view = new AdminPostCategoryView();
        view.categoryService = this.categoryService;
        view.buildUi();
        final Method method =
                AdminPostCategoryView.class.getDeclaredMethod("deleteCategory", PostCategoryResponseDto.class);
        method.setAccessible(true);
        method.invoke(view, category);
    }
}

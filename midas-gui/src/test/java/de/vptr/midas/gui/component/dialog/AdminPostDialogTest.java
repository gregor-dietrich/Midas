package de.vptr.midas.gui.component.dialog;

import static de.vptr.midas.gui.util.UiTestUtil.findButton;
import static de.vptr.midas.gui.util.UiTestUtil.findComponent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import jakarta.annotation.Nullable;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.vaadin.flow.component.combobox.ComboBox;

import de.vptr.midas.gui.dto.PostCategoryResponseDto;
import de.vptr.midas.gui.dto.PostDto;
import de.vptr.midas.gui.dto.PostResponseDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.service.PostService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.MockDataUtil;

@ExtendWith(MockitoExtension.class)
class AdminPostDialogTest extends AbstractDialogTest {

    @Mock
    PostService postService;

    @Mock
    UserService userService;

    @SuppressWarnings("NullAway.Init")
    private AdminPostDialog dialog;

    @Test
    void open_shouldLeaveAnExpiredSessionToTheErrorHandler() {
        when(this.userService.getCurrentUser()).thenThrow(new AuthenticationException("Session expired"));

        this.dialog = new AdminPostDialog(this.postService, this.userService, this.onSave, this.onAuthFailure);

        assertThatExceptionOfType(AuthenticationException.class).isThrownBy(() -> this.dialog.open(null, List.of()));
        assertThat(this.dialog.isOpened()).isFalse();
        this.notificationMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void save_shouldKeepCategory_whenListIsNullOrEmpty(final List<PostCategoryResponseDto> categories) {
        final var field = this.openForEdit("Old", categories);

        assertThat(field.getItemLabelGenerator().apply(field.getValue())).isEqualTo("Old");
        assertThat(this.save().getCategoryPublicId()).isEqualTo("c1");
    }

    @Test
    void save_shouldKeepCategory_whenListLacksIt() {
        final var field = this.openForEdit("Old", List.of(category("c2", "Other")));

        assertThat(field.getListDataView().getItems()).extracting(PostCategoryResponseDto::getPublicId)
                .containsExactly("c2", "c1");
        assertThat(field.getItemLabelGenerator().apply(field.getValue())).isEqualTo("Old");
        final var saved = this.save();
        assertThat(saved.getCategoryPublicId()).isEqualTo("c1");
        assertThat(saved.getCategoryName()).isEqualTo("Old");
    }

    @Test
    void open_shouldNotAddCategory_whenListHasIt() {
        final var field = this.openForEdit("Old", List.of(category("c1", "Old")));

        assertThat(field.getListDataView().getItems()).hasSize(1);
        assertThat(this.save().getCategoryPublicId()).isEqualTo("c1");
    }

    @Test
    void save_shouldSaveNoCategory_whenFieldIsCleared() {
        this.openForEdit("Old", List.of()).clear();

        assertThat(this.save().getCategoryPublicId()).isNull();
    }

    @Test
    void open_shouldLabelCategoryWithItsId_whenRowHasNoName() {
        final var field = this.openForEdit(null, List.of());

        assertThat(field.getItemLabelGenerator().apply(field.getValue())).isEqualTo("c1");
        assertThat(this.save().getCategoryPublicId()).isEqualTo("c1");
    }

    @Test
    void open_shouldAddNoCategory_forNewPost() {
        when(this.userService.getCurrentUser())
                .thenReturn(Optional.of(MockDataUtil.createUserResponseDto("u1", "author", "author@example.com")));

        this.dialog = new AdminPostDialog(this.postService, this.userService, this.onSave, this.onAuthFailure);
        this.dialog.open(null, List.of());

        assertThat(categoryField(this.dialog).getListDataView().getItems()).isEmpty();
    }

    private static PostCategoryResponseDto category(final String id, final String name) {
        return new PostCategoryResponseDto().publicId(id).name(name);
    }

    private ComboBox<PostCategoryResponseDto> openForEdit(@Nullable final String categoryName,
            final List<PostCategoryResponseDto> categories) {
        this.dialog = new AdminPostDialog(this.postService, this.userService, this.onSave, this.onAuthFailure);
        final var post = new PostResponseDto().publicId("p1").title("Title").content("Content").username("author")
                .categoryPublicId("c1");
        if (categoryName != null) {
            post.setCategoryName(categoryName);
        }
        this.dialog.open(post, categories);
        return categoryField(this.dialog);
    }

    private PostDto save() {
        findButton(this.dialog, "Save").click();
        final var captor = ArgumentCaptor.forClass(PostDto.class);
        verify(this.postService).updatePost(captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<PostCategoryResponseDto> categoryField(final AdminPostDialog dialog) {
        return (ComboBox<PostCategoryResponseDto>) findComponent(dialog, ComboBox.class,
                field -> "Category".equals(field.getLabel()));
    }
}

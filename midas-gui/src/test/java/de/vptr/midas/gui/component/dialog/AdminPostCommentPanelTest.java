package de.vptr.midas.gui.component.dialog;

import static de.vptr.midas.gui.util.UiTestUtil.findButton;
import static de.vptr.midas.gui.util.UiTestUtil.findComponent;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.WebApplicationException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.vaadin.flow.component.textfield.TextArea;

import de.vptr.midas.gui.dto.PostCommentDto;
import de.vptr.midas.gui.dto.PostResponseDto;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.PostCommentService;
import de.vptr.midas.gui.util.NotificationUtil;

@ExtendWith(MockitoExtension.class)
class AdminPostCommentPanelTest extends AbstractDialogTest {

    @Mock
    PostCommentService commentService;

    @Test
    void postComment_showsOneSuccessMessage() {
        final var panel = new AdminPostCommentPanel(this.commentService, this.onAuthFailure);

        panel.open(new PostResponseDto().publicId("p1").title("News"));
        findComponent(panel, TextArea.class, field -> "Comment".equals(field.getLabel())).setValue("Nice post");
        findButton(panel, "Save").click();

        verify(this.commentService).createComment(any(PostCommentDto.class));
        this.notificationMock.verify(() -> NotificationUtil.showSuccess("Comment saved successfully"));
        this.notificationMock.verifyNoMoreInteractions();
    }

    /** Only a refusal (422) carries a reason meant for the user. */
    @ParameterizedTest
    @CsvSource({ "422,Failed: comments are off,Failed: comments are off",
            "400,Backend request failed,Saving comment failed. Please try again." })
    void postComment_showsBackendReason_onlyWhenRefused(final int status, final String message, final String shown) {
        final var panel = new AdminPostCommentPanel(this.commentService, this.onAuthFailure);
        final var failure = new ServiceException(message, new WebApplicationException(status));
        when(this.commentService.createComment(any(PostCommentDto.class))).thenThrow(failure);

        panel.open(new PostResponseDto().publicId("p1").title("News"));
        findComponent(panel, TextArea.class, field -> "Comment".equals(field.getLabel())).setValue("Nice post");
        findButton(panel, "Save").click();

        this.notificationMock.verify(() -> NotificationUtil.showError(failure, shown));
    }
}

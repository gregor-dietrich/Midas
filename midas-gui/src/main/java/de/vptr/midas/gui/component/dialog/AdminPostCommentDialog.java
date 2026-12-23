package de.vptr.midas.gui.component.dialog;

import java.util.Objects;

import de.vptr.midas.gui.dto.PostCommentDto;
import de.vptr.midas.gui.service.PostCommentService;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/** Dialog for editing post comments in the admin view. */
public class AdminPostCommentDialog extends AbstractPostCommentDialogBase {

    /** Creates a new AdminPostCommentDialog. */
    public AdminPostCommentDialog(final PostCommentService commentService, final Runnable onSave,
            final Runnable onAuthFailure) {
        super(commentService, onSave, onAuthFailure);
    }

    /** Opens the dialog for editing an existing comment. */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP2",
            justification = "Comment reference intentionally stored for use in save operation")
    public void open(final PostCommentDto comment) {
        this.currentComment = comment;
        this.initLayout("Edit Comment", null);
    }

    @Override
    protected void performSave() {
        this.commentService.updateComment(Objects.requireNonNull(this.currentComment));
    }
}

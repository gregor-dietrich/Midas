package de.vptr.midas.gui.component;

import java.util.Comparator;
import java.util.stream.Stream;

import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.data.provider.CallbackDataProvider.FetchCallback;
import com.vaadin.flow.data.provider.Query;

import de.vptr.midas.gui.dto.UserResponseDto;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.NotificationUtil;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Combo box over all users, loaded page by page, or searched once a filter is typed. An expired session is left to the
 * session's error handler.
 */
@SuppressFBWarnings(value = "EI_EXPOSE_REP2",
        justification = "Service reference intentionally stored for runtime behavior")
public class UserPicker extends ComboBox<UserResponseDto> {

    private final transient UserService userService;

    /** Creates a new UserPicker. */
    public UserPicker(final String label, final UserService userService) {
        super(label);
        this.setPlaceholder("Search by username...");
        this.userService = userService;
        this.setItemLabelGenerator(
                user -> user.getUsername() + " (" + (user.getEmail() != null ? user.getEmail() : "no email") + ")");
        this.setItems((FetchCallback<UserResponseDto, String>) this::fetchUsers);
    }

    private Stream<UserResponseDto> fetchUsers(final Query<UserResponseDto, String> query) {
        // Vaadin rejects a fetch that leaves either unread, also one that fails
        final var offset = query.getOffset();
        final var limit = query.getLimit();
        try {
            final var filter = query.getFilter().orElse("").trim();
            return filter.isEmpty() ? this.userService.getAllUsers(query.getPage(), query.getPageSize()).stream()
                    : this.userService.searchUsers(filter).stream()
                            // The search has no order of its own, and each page asks it again
                            .sorted(Comparator.comparing(UserResponseDto::getUsername)).skip(offset).limit(limit);
        } catch (final ServiceException e) {
            NotificationUtil.showError(e, "Loading users failed. Please try again.");
            return Stream.empty();
        }
    }
}

package de.vptr.midas.gui.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;

import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;

import de.vptr.midas.gui.component.button.SearchButton;
import de.vptr.midas.gui.dto.UserGroupResponseDto;
import de.vptr.midas.gui.dto.UserRankResponseDto;
import de.vptr.midas.gui.dto.UserResponseDto;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.UserGroupService;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.MockDataUtil;
import de.vptr.midas.gui.util.UiTestUtil;

@SuppressWarnings("UnnecessaryAssignment")
class UserGroupViewTest extends AbstractUiTestBase {

    private static final UserGroupResponseDto MINE = new UserGroupResponseDto().publicId("g1").name("Chess club");
    private static final UserGroupResponseDto OTHER = new UserGroupResponseDto().publicId("g2").name("Book club");

    @Mock
    UserGroupService groupService;

    @Mock
    UserService userService;

    private UserGroupView view;

    @BeforeEach
    void setUp() {
        this.view = spy(new UserGroupView());
        this.view.groupService = this.groupService;
        this.view.userService = this.userService;
        doAnswer(invocation -> {
            final Object result;
            try {
                result = invocation.<Supplier<?>>getArgument(0).get();
            } catch (final ServiceException e) {
                invocation.<Consumer<Throwable>>getArgument(2).accept(e);
                return null;
            }
            invocation.<Consumer<Object>>getArgument(1).accept(result);
            return null;
        }).when(this.view).loadDataAsync(any(), any(), any(), anyInt());
        when(this.groupService.searchGroups("club")).thenReturn(List.of(MINE, OTHER));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void search_shouldFindGroups_whenTheUserMayNotReadTheirOwn(final boolean withRank) {
        final var refused = new ServiceException("Forbidden");
        when(this.groupService.getAllGroups(anyInt(), anyInt())).thenThrow(refused);
        lenient().when(this.groupService.getGroupsByUser("u1")).thenThrow(refused);
        this.openAs(withRank ? withRank(false, false) : user());

        this.search();

        assertThat(this.shown(0)).isEmpty();
        assertThat(this.shown(1)).containsExactly(MINE, OTHER);
    }

    @ParameterizedTest
    @CsvSource({ "true, false", "false, true" })
    void search_shouldListTheUsersOwnGroupsApart(final boolean edit, final boolean delete) {
        when(this.groupService.getGroupsByUser("u1")).thenReturn(List.of(MINE));
        this.openAs(withRank(edit, delete));

        this.search();

        assertThat(this.shown(0)).containsExactly(MINE);
        assertThat(this.shown(1)).containsExactly(OTHER);
    }

    private static UserResponseDto user() {
        return MockDataUtil.createUserResponseDto("u1", "anna", "anna@example.org");
    }

    private static UserResponseDto withRank(final boolean edit, final boolean delete) {
        return user().rank(new UserRankResponseDto().userGroupEdit(edit).userGroupDelete(delete));
    }

    private void openAs(final UserResponseDto user) {
        when(this.userService.getCurrentUser()).thenReturn(Optional.of(user));
        this.view.beforeEnter(mock(BeforeEnterEvent.class));
    }

    private void search() {
        UiTestUtil.findComponent(this.view, TextField.class, ignore -> true).setValue("club");
        UiTestUtil.findComponent(this.view, SearchButton.class, ignore -> true).click();
    }

    private List<Object> shown(final int index) {
        final Grid<?> grid = UiTestUtil.findComponents(this.view, Grid.class).get(index);
        return grid.getListDataView().getItems().<Object>map(group -> group).toList();
    }
}

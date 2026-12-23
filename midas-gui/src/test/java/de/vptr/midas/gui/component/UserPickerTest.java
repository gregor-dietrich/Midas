package de.vptr.midas.gui.component;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import com.vaadin.flow.data.provider.DataProvider;
import com.vaadin.flow.data.provider.Query;

import de.vptr.midas.gui.dto.UserResponseDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.service.UserService;
import de.vptr.midas.gui.util.MockDataUtil;
import de.vptr.midas.gui.util.NotificationUtil;

@ExtendWith(MockitoExtension.class)
class UserPickerTest {

    private static final List<UserResponseDto> USERS = IntStream.range(0, 60)
            .mapToObj(i -> MockDataUtil.createUserResponseDto("u" + i, "user" + (100 + i), "user" + i + "@example.org"))
            .toList();

    @Mock
    UserService userService;

    private MockedStatic<NotificationUtil> notificationMock;
    private UserPicker picker;

    @BeforeEach
    void setUp() {
        this.notificationMock = mockStatic(NotificationUtil.class);
        this.picker = new UserPicker("User", this.userService);
    }

    @AfterEach
    void tearDown() {
        this.notificationMock.close();
    }

    private static Query<UserResponseDto, String> query(final int offset, final int limit, final String filter) {
        return new Query<>(offset, limit, List.of(), Comparator.comparingInt(Object::hashCode), filter);
    }

    @SuppressWarnings("unchecked")
    private List<UserResponseDto> fetch(final Query<UserResponseDto, String> query) {
        return ((DataProvider<UserResponseDto, String>) this.picker.getDataProvider()).fetch(query).toList();
    }

    @Test
    void fetch_shouldRequestTheSecondPageAsPageOne_andReturnItComplete() {
        when(this.userService.getAllUsers(1, 50)).thenReturn(USERS.subList(10, 60));

        assertThat(this.fetch(query(50, 50, ""))).containsExactlyElementsOf(USERS.subList(10, 60));
    }

    @Test
    void fetch_shouldCutFilteredResults_byOffsetAndLimit() {
        when(this.userService.searchUsers("user")).thenReturn(USERS);

        assertThat(this.fetch(query(20, 10, " user "))).containsExactlyElementsOf(USERS.subList(20, 30));
    }

    @Test
    void fetch_shouldSortFilteredResults_whichTheApiReturnsInNoFixedOrder() {
        when(this.userService.searchUsers("user")).thenReturn(USERS.subList(0, 10).reversed());

        assertThat(this.fetch(query(0, 50, "user"))).containsExactlyElementsOf(USERS.subList(0, 10));
    }

    @Test
    void fetch_shouldTreatBlankFilters_asNone() {
        when(this.userService.getAllUsers(0, 50)).thenReturn(USERS.subList(0, 1));

        assertThat(this.fetch(query(0, 50, "  "))).hasSize(1);
        verify(this.userService).getAllUsers(0, 50);
        verifyNoMoreInteractions(this.userService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "user" })
    void fetch_shouldNotifyAndReturnNothing_onServiceException(final String filter) {
        final var failure = new ServiceException("boom");
        if (filter.isEmpty()) {
            when(this.userService.getAllUsers(anyInt(), anyInt())).thenThrow(failure);
        } else {
            when(this.userService.searchUsers(filter)).thenThrow(failure);
        }
        final var query = spy(query(0, 50, filter));

        assertThat(this.fetch(query)).isEmpty();
        this.notificationMock.verify(() -> NotificationUtil.showError(eq(failure), any(String.class)));
        // Vaadin rejects a fetch that leaves these unread
        verify(query, atLeastOnce()).getOffset();
        verify(query, atLeastOnce()).getLimit();
    }

    @Test
    void fetch_shouldPassAnAuthenticationExceptionOn() {
        when(this.userService.getAllUsers(0, 50)).thenThrow(new AuthenticationException("Session expired"));

        assertThatThrownBy(() -> this.fetch(query(0, 50, ""))).isInstanceOf(AuthenticationException.class);
        this.notificationMock.verifyNoInteractions();
    }

    @Test
    void itemLabel_shouldNameTheEmailOrItsAbsence() {
        final var label = this.picker.getItemLabelGenerator();

        assertThat(label.apply(USERS.get(0))).isEqualTo("user100 (user0@example.org)");
        assertThat(label.apply(new UserResponseDto().username("ben"))).isEqualTo("ben (no email)");
    }
}

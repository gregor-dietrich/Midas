package de.vptr.midas.gui.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import de.vptr.midas.gui.dto.UserRankDto;
import de.vptr.midas.gui.service.UserRankService;

@SuppressWarnings("UnnecessaryAssignment")
class AdminPostCommentViewTest extends AbstractUiTestBase {

    @Test
    void buildUi_shouldLimitTheSearchAsTheApiDoes() {
        final var view = new AdminPostCommentView();
        view.userRankService = mock(UserRankService.class);
        when(view.userRankService.getCurrentUserRank()).thenReturn(new UserRankDto());

        view.buildUi();

        assertThat(view.searchField).isNotNull();
        assertThat(view.searchField.getMaxLength()).isEqualTo(100);
    }
}

package de.vptr.midas.gui.view;

import static org.mockito.Mockito.lenient;

import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mock;

import com.vaadin.flow.router.BeforeEnterEvent;

import de.vptr.midas.gui.service.AuthService;
import de.vptr.midas.gui.service.ThemeService;
import de.vptr.midas.gui.service.UserRankService;

/** Base class for main layout tests to avoid code duplication. */
public abstract class AbstractMainLayoutTestBase {

    @Mock
    protected AuthService authService;

    @Mock
    protected ThemeService themeService;

    @Mock
    protected UserRankService userRankService;

    @Mock
    protected BeforeEnterEvent event;

    protected abstract AbstractMainLayoutBase getLayout();

    @BeforeEach
    void setUp() {
        lenient().when(this.themeService.getCurrentTheme()).thenReturn(ThemeService.Theme.LIGHT);
        // Skip Vaadin component initialization unless a test asks for it
        this.getLayout().initialized = true;
    }
}

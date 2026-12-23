package de.vptr.midas.gui.component.dialog;

import static de.vptr.midas.gui.util.UiTestUtil.findButton;
import static de.vptr.midas.gui.util.UiTestUtil.findComponents;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.MockedStatic;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.data.provider.DataProvider;
import com.vaadin.flow.data.provider.Query;

import de.vptr.midas.gui.dto.UserResponseDto;
import de.vptr.midas.gui.util.NotificationUtil;

/** Base class for dialog tests providing common setup and mocks. */
public abstract class AbstractDialogTest {

    protected UI ui;
    protected Runnable onSave;
    protected Runnable onAuthFailure;
    protected MockedStatic<NotificationUtil> notificationMock;

    @BeforeEach
    void setUpBase() {
        this.ui = new UI();
        UI.setCurrent(this.ui);
        this.onSave = mock(Runnable.class);
        this.onAuthFailure = mock(Runnable.class);
        this.notificationMock = mockStatic(NotificationUtil.class);
    }

    /** Selects the user in the panel's combo box, which has to offer them, and clicks "Add User". */
    @SuppressWarnings("unchecked")
    protected static void addOfferedUser(final Component panel, final UserResponseDto user) {
        final var combo = (ComboBox<UserResponseDto>) findComponents(panel, ComboBox.class).get(0);
        final var provider = (DataProvider<UserResponseDto, String>) combo.getDataProvider();
        assertThat(provider.fetch(new Query<>())).contains(user);
        combo.setValue(user);
        findButton(panel, "Add User").click();
    }

    @AfterEach
    void tearDownBase() {
        UI.setCurrent(null);
        if (this.notificationMock != null) {
            this.notificationMock.close();
        }
    }
}

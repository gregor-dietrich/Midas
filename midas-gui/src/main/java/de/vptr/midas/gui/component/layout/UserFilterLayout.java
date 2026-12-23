package de.vptr.midas.gui.component.layout;

import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;

import de.vptr.midas.gui.component.UserPicker;
import de.vptr.midas.gui.component.button.FilterButton;
import de.vptr.midas.gui.service.UserService;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/** Layout for filtering by user. */
public class UserFilterLayout extends HorizontalLayout {

    private final UserPicker userPicker;

    /** Initializes UserFilterLayout. */
    public UserFilterLayout(final ComponentEventListener<ClickEvent<Button>> filterAction,
            final UserService userService) {
        this.setAlignItems(Alignment.END);
        this.setSpacing(true);

        this.userPicker = new UserPicker("Filter by User", userService);
        this.userPicker.setWidth("200px");

        this.add(this.userPicker, new FilterButton(filterAction, "Filter by User"));
    }

    @SuppressFBWarnings(value = "EI_EXPOSE_REP",
            justification = "Expose user picker intentionally so parent views can use it")
    public UserPicker getUserPicker() {
        return this.userPicker;
    }
}

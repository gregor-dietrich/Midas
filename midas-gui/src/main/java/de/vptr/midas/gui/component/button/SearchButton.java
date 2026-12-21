package de.vptr.midas.gui.component.button;

import org.vaadin.lineawesome.LineAwesomeIcon;

import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;

/** Button for search actions. */
public class SearchButton extends Button {

    /** Initializes SearchButton. */
    public SearchButton(final ComponentEventListener<ClickEvent<Button>> searchAction, final String tooltipText,
            final ButtonVariant... variants) {
        super("", searchAction);
        this.setIcon(LineAwesomeIcon.SEARCH_SOLID.create());
        this.setTooltipText(tooltipText);
        this.addThemeVariants(variants);
    }
}

package de.vptr.midas.gui.component.button;

import org.vaadin.lineawesome.LineAwesomeIcon;

import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;

/** Button for filter actions. */
public class FilterButton extends Button {

    /** Initializes FilterButton. */
    public FilterButton(final ComponentEventListener<ClickEvent<Button>> filterAction, final String tooltipText,
            final ButtonVariant... variants) {
        super("", filterAction);
        this.setIcon(LineAwesomeIcon.FILTER_SOLID.create());
        this.setTooltipText(tooltipText);
        this.addThemeVariants(variants);
    }
}

package de.vptr.midas.gui;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.theme.lumo.Lumo;

/** Component. */
@StyleSheet("/" + Lumo.STYLESHEET)
@StyleSheet("/styles.css")
@PageTitle("Midas")
// Keep a transport that sends the client's requests over XHR, as the default does: AuthService.renewSession needs it.
@Push
public class AppConfig implements AppShellConfigurator {
}

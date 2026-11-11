package pe.edu.monitoreo;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class WorkspaceNavigation extends VBox {
    private record Group(String title, List<String> tabs) {}

    private static final List<Group> GROUPS = List.of(
        new Group("General", List.of("Inicio")),
        new Group("Catálogo", List.of("Producto Plaza Vea", "Productos", "Configurar monitoreo", "Fuentes", "Productos Homologados")),
        new Group("Seguimiento", List.of("Extracción y homologación", "Alertas", "Historial y reportes")),
        new Group("Administración", List.of("Usuarios", "Roles"))
    );

    WorkspaceNavigation(TabPane tabs, String account, Button logout) {
        getStyleClass().add("workspace-navigation");
        setMinWidth(Region.USE_PREF_SIZE);
        setMaxWidth(Region.USE_PREF_SIZE);

        var toggle = new Button("Ocultar menú", new Label("☰"));
        toggle.setAccessibleText("Ocultar menú");
        toggle.getStyleClass().add("navigation-toggle");
        var identity = new VBox(8, Branding.logo(108), new Label("Monitoreo de precios"));
        identity.getStyleClass().add("navigation-brand");

        var groups = new VBox(6);
        groups.setMinWidth(0);
        var entries = new LinkedHashMap<Tab, ToggleButton>();
        var sections = new LinkedHashMap<Tab, TitledPane>();
        for (var group : GROUPS) {
            var links = new VBox(3);
            var section = new TitledPane(group.title(), links);
            section.setExpanded(false);
            section.setAnimated(false);
            section.getStyleClass().add("navigation-group");
            for (var tab : tabs.getTabs()) {
                if (!group.tabs().contains(tab.getText())) continue;
                var link = new ToggleButton(tab.getText());
                link.setAlignment(Pos.CENTER_LEFT);
                link.setWrapText(true);
                link.setMinWidth(0);
                link.setMaxWidth(Double.MAX_VALUE);
                link.getStyleClass().add("navigation-link");
                link.setOnAction(event -> {
                    tabs.getSelectionModel().select(tab);
                    link.setSelected(true);
                    section.setExpanded(true);
                });
                links.getChildren().add(link);
                entries.put(tab, link);
                sections.put(tab, section);
            }
            if (links.getChildren().isEmpty()) continue;
            groups.getChildren().add(section);
            section.expandedProperty().addListener((obs, previous, expanded) -> {
                if (expanded) {
                    for (var other : groups.getChildren()) {
                        if (other != section) ((TitledPane) other).setExpanded(false);
                    }
                }
            });
        }

        var accountLabel = new Label(account);
        accountLabel.setWrapText(true);
        accountLabel.getStyleClass().add("navigation-account");
        var session = new VBox(8, accountLabel, logout);
        session.getStyleClass().add("navigation-session");
        var scroll = new ScrollPane(groups);
        scroll.getStyleClass().add("navigation-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setMinHeight(0);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().addAll(toggle, identity, scroll, session);

        toggle.setOnAction(event -> setExpanded(toggle, !scroll.isVisible(), identity, scroll, session));
        setExpanded(toggle, true, identity, scroll, session);
        tabs.getSelectionModel().selectedItemProperty().addListener((obs, previous, selected) ->
            highlight(selected, entries, sections));
        highlight(tabs.getSelectionModel().getSelectedItem(), entries, sections);
    }

    private void setExpanded(Button toggle, boolean expanded, Region... sections) {
        for (var section : sections) {
            section.setVisible(expanded);
            section.setManaged(expanded);
        }
        setPrefWidth(expanded ? 224 : 57);
        toggle.setContentDisplay(expanded ? ContentDisplay.LEFT : ContentDisplay.GRAPHIC_ONLY);
        String action = expanded ? "Ocultar menú" : "Mostrar menú";
        toggle.setText(action);
        toggle.setAccessibleText(action);
    }

    private static void highlight(Tab selected, Map<Tab, ToggleButton> entries, Map<Tab, TitledPane> sections) {
        entries.forEach((tab, button) -> button.setSelected(tab == selected));
        var section = sections.get(selected);
        if (section != null) section.setExpanded(true);
    }
}

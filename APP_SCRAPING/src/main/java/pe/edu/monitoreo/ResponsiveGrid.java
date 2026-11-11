package pe.edu.monitoreo;

import javafx.scene.Node;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

final class ResponsiveGrid extends GridPane {
    ResponsiveGrid(int columns, int compactColumns, double threshold, Node... children) {
        setMinWidth(0);
        setHgap(16);
        setVgap(14);
        getChildren().addAll(children);
        arrange(columns, children);
        widthProperty().addListener((obs, previous, width) -> {
            boolean compact = width.doubleValue() < threshold;
            if (compact != (getColumnConstraints().size() == compactColumns)) {
                arrange(compact ? compactColumns : columns, children);
            }
        });
    }

    private void arrange(int columns, Node[] children) {
        getColumnConstraints().clear();
        for (int index = 0; index < columns; index++) {
            var column = new ColumnConstraints();
            column.setPercentWidth(100.0 / columns);
            column.setHgrow(Priority.ALWAYS);
            getColumnConstraints().add(column);
        }
        for (int index = 0; index < children.length; index++) {
            Node child = children[index];
            if (child instanceof Region region) {
                region.setMinWidth(0);
                region.setMaxWidth(Double.MAX_VALUE);
            }
            setConstraints(child, index % columns, index / columns);
            setValignment(child, javafx.geometry.VPos.TOP);
        }
    }
}

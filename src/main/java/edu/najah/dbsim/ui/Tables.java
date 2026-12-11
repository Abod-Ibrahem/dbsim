package edu.najah.dbsim.ui;

import java.util.function.Consumer;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;

/** Helpers for tables. */
final class Tables {

    private Tables() {
    }

    static <S, T> TableColumn<S, T> column(TableView<S> table, String title, double width, Function<S, T> value) {
        TableColumn<S, T> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(value.apply(cell.getValue())));
        table.getColumns().add(column);
        return column;
    }

    static void empty(TableView<?> table, String text) {
        table.setPlaceholder(new Label(text));
    }

    /** Runs the action when a row is double-clicked. */
    static <S> void onDoubleClick(TableView<S> table, Consumer<S> action) {
        table.setRowFactory(view -> {
            TableRow<S> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    action.accept(row.getItem());
                }
            });
            return row;
        });
    }

    /** The buttons can be used only while a row is selected. */
    static void enableForSelection(TableView<?> table, Node... buttons) {
        for (Node button : buttons) {
            button.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        }
    }
}

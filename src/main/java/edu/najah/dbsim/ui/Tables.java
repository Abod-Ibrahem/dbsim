package edu.najah.dbsim.ui;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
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

    /** The button can be used only while a row for which this is true is selected. */
    static <S> void enableFor(Node button, TableView<S> table, Predicate<S> allowed) {
        button.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            S selected = table.getSelectionModel().getSelectedItem();
            return selected == null || !allowed.test(selected);
        }, table.getSelectionModel().selectedItemProperty()));
    }

    /** The buttons can be used only while a row is selected. */
    static void enableForSelection(TableView<?> table, Node... buttons) {
        for (Node button : buttons) {
            button.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        }
    }

    /** A schedule as in textbooks: one line per operation and one column per transaction. */
    static <S> void schedule(TableView<S> table, List<String> labels, Function<S, String> txn,
                             Function<S, String> operation) {
        table.getColumns().clear();
        TableColumn<S, Object> number = column(table, "#", 40, row -> "");
        number.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(Object item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : String.valueOf(getIndex() + 1));
            }
        });
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i);
            TableColumn<S, String> column = column(table, label, 130,
                    row -> label.equals(txn.apply(row)) ? operation.apply(row) : "");
            String style = "-fx-text-fill: " + Format.txnColor(i) + "; -fx-font-weight: bold;";
            column.setCellFactory(c -> new TableCell<>() {
                @Override
                protected void updateItem(String text, boolean empty) {
                    super.updateItem(text, empty);
                    setText(empty ? null : text);
                    setStyle(isSelected() ? "-fx-font-weight: bold;" : style);
                }
            });
        }
        table.getColumns().forEach(column -> {
            column.setSortable(false);
            column.setReorderable(false);
        });
    }
}

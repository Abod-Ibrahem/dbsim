package edu.najah.dbsim.ui;

import edu.najah.dbsim.service.RunRow;
import java.util.List;
import java.util.function.Function;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.util.StringConverter;

/** Two runs of the same simulation, side by side. */
public class CompareController extends Controller {

    record Line(String name, String first, String second) {

        boolean differs() {
            return !first.equals(second);
        }
    }

    @FXML private Label title;
    @FXML private ComboBox<RunRow> firstBox;
    @FXML private ComboBox<RunRow> secondBox;
    @FXML private TableView<Line> table;

    private RunRow first;
    private RunRow second;

    void setRuns(RunRow one, RunRow other) {
        List<RunRow> ordered = inOrder(one, other);
        first = ordered.getFirst();
        second = ordered.getLast();
    }

    /** The older run first. */
    static List<RunRow> inOrder(RunRow one, RunRow other) {
        return one.id() < other.id() ? List.of(one, other) : List.of(other, one);
    }

    @Override
    protected void open() {
        title.setText("Compare runs: " + first.simulation());
        Tables.column(table, "", 180, Line::name);
        Tables.column(table, "First run", 260, Line::first);
        Tables.column(table, "Second run", 260, Line::second);
        table.getColumns().forEach(column -> column.setSortable(false));
        table.setRowFactory(view -> new TableRow<>() {
            @Override
            protected void updateItem(Line line, boolean empty) {
                super.updateItem(line, empty);
                getStyleClass().remove("different");
                if (!empty && line.differs()) {
                    getStyleClass().add("different");
                }
            }
        });
        setUp(firstBox, first);
        setUp(secondBox, second);
        compare();
        background(() -> app.runQueries.list(app.user()).stream()
                .filter(run -> run.simulationId() == first.simulationId()).toList(), this::fillBoxes);
    }

    private void setUp(ComboBox<RunRow> box, RunRow run) {
        box.setConverter(new StringConverter<>() {
            @Override
            public String toString(RunRow row) {
                return row == null ? "" : "Run " + row.id() + ": " + Format.name(row.mode()) + ", "
                        + Format.name(row.isolation());
            }

            @Override
            public RunRow fromString(String text) {
                return null;
            }
        });
        box.setValue(run);
    }

    private void fillBoxes(List<RunRow> runs) {
        for (ComboBox<RunRow> box : List.of(firstBox, secondBox)) {
            int id = box.getValue().id();
            box.getItems().setAll(runs);
            runs.stream().filter(run -> run.id() == id).findFirst().ifPresent(box::setValue);
        }
        compare();
    }

    @FXML
    private void compare() {
        if (firstBox.getValue() == null || secondBox.getValue() == null) {
            return;
        }
        table.getItems().setAll(lines(firstBox.getValue(), secondBox.getValue()));
    }

    /** The numbers come from the view v_execution_summary. */
    static List<Line> lines(RunRow first, RunRow second) {
        return List.of(
                line("Mode", run -> Format.name(run.mode()), first, second),
                line("Isolation level", run -> Format.name(run.isolation()), first, second),
                line("Deadlocks handled by", run -> Format.name(run.policy()), first, second),
                line("Status", run -> Format.name(run.status()), first, second),
                line("Steps", RunRow::steps, first, second),
                line("Commits", RunRow::commits, first, second),
                line("Aborts", RunRow::aborts, first, second),
                line("Lock waits", RunRow::waits, first, second),
                line("Deadlocks", RunRow::deadlocks, first, second),
                line("Anomalies", RunRow::anomalies, first, second),
                line("Serializable", RunRow::serializableText, first, second),
                line("Commits per step", RunRow::throughput, first, second));
    }

    private static Line line(String name, Function<RunRow, Object> value, RunRow first, RunRow second) {
        return new Line(name, Format.text(value.apply(first)), Format.text(value.apply(second)));
    }

    @FXML
    private void back() {
        app.show("runs");
    }
}

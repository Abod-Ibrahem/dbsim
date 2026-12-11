package edu.najah.dbsim.ui;

import edu.najah.dbsim.service.RunRow;
import java.util.List;
import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableView;

/** The saved runs that the user may see. */
public class RunsController extends Controller {

    @FXML private TableView<RunRow> table;
    @FXML private Button openButton;
    @FXML private Button continueButton;
    @FXML private Button compareButton;
    @FXML private Button pdfButton;

    @Override
    protected void open() {
        addColumns();
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        Tables.empty(table, "There are no saved runs yet.");
        var selected = table.getSelectionModel().getSelectedItems();
        openButton.disableProperty().bind(Bindings.size(selected).isNotEqualTo(1));
        pdfButton.disableProperty().bind(Bindings.size(selected).isNotEqualTo(1));
        continueButton.disableProperty().bind(Bindings.createBooleanBinding(
                () -> selected.size() != 1 || isFinished(selected.getFirst()), selected));
        compareButton.disableProperty().bind(Bindings.createBooleanBinding(() -> selected.size() != 2
                || selected.get(0).simulationId() != selected.get(1).simulationId(), selected));
        Tables.onDoubleClick(table, row -> showRun(row.id()));
        refresh();
    }

    private static boolean isFinished(RunRow run) {
        return switch (run.status()) {
            case COMPLETED, FAILED -> true;
            default -> false;
        };
    }

    private void addColumns() {
        Tables.column(table, "Run", 50, RunRow::id);
        Tables.column(table, "Simulation", 170, RunRow::simulation);
        Tables.column(table, "Started by", 120, RunRow::startedBy);
        Tables.column(table, "Mode", 85, run -> Format.name(run.mode()));
        Tables.column(table, "Isolation", 125, run -> Format.name(run.isolation()));
        Tables.column(table, "Status", 90, run -> Format.name(run.status()));
        Tables.column(table, "Steps", 50, RunRow::steps);
        Tables.column(table, "Commits", 65, RunRow::commits);
        Tables.column(table, "Aborts", 55, RunRow::aborts);
        Tables.column(table, "Deadlocks", 75, RunRow::deadlocks);
        Tables.column(table, "Anomalies", 75, RunRow::anomalies);
        Tables.column(table, "Serializable", 85, RunRow::serializableText);
        Tables.column(table, "Started", 130, run -> Format.date(run.startedAt()));
    }

    @FXML
    private void refresh() {
        background(() -> app.runQueries.list(app.user()), rows -> table.getItems().setAll(rows));
    }

    @FXML
    private void openRun() {
        showRun(table.getSelectionModel().getSelectedItem().id());
    }

    @FXML
    private void continueRun() {
        continueRun(table.getSelectionModel().getSelectedItem().id());
    }

    @FXML
    private void pdf() {
        runPdf(table.getSelectionModel().getSelectedItem().id());
    }

    /** Two runs of the same simulation. */
    @FXML
    private void compare() {
        List<RunRow> two = List.copyOf(table.getSelectionModel().getSelectedItems());
        app.<CompareController>show("compare", c -> c.setRuns(two.get(0), two.get(1)));
    }
}

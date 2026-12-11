package edu.najah.dbsim.ui;

import edu.najah.dbsim.service.SimulationRow;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.TableView;

/** The simulations of the logged-in user. */
public class SimulationsController extends Controller {

    @FXML private TableView<SimulationRow> table;
    @FXML private Button editButton;
    @FXML private Button runButton;
    @FXML private Button duplicateButton;
    @FXML private Button deleteButton;

    @Override
    protected void open() {
        Tables.column(table, "Name", 240, SimulationRow::name);
        Tables.column(table, "Description", 300, SimulationRow::description);
        Tables.column(table, "Public", 70, row -> row.isPublic() ? "Yes" : "No");
        Tables.column(table, "Transactions", 100, SimulationRow::transactions);
        Tables.column(table, "Runs", 60, SimulationRow::runs);
        Tables.column(table, "Last change", 140, row -> Format.date(row.updatedAt()));
        Tables.empty(table, "You have no simulations yet. Press New, or start from a template.");
        Tables.enableForSelection(table, editButton, runButton, duplicateButton, deleteButton);
        Tables.onDoubleClick(table, row -> editSimulation(row.id()));
        refresh();
    }

    private void refresh() {
        background(() -> app.simulations.mine(app.user()), rows -> table.getItems().setAll(rows));
    }

    private SimulationRow selected() {
        return table.getSelectionModel().getSelectedItem();
    }

    @FXML
    private void create() {
        editSimulation(null);
    }

    @FXML
    private void edit() {
        editSimulation(selected().id());
    }

    @FXML
    private void run() {
        startRun(selected().id());
    }

    @FXML
    private void duplicate() {
        int id = selected().id();
        background(() -> app.simulations.copy(app.user(), id), copy -> refresh());
    }

    @FXML
    private void delete() {
        SimulationRow row = selected();
        String runs = row.runs() == 0 ? "" : " Its " + row.runs() + " saved run(s) will be deleted too.";
        if (app.confirm("Delete \"" + row.name() + "\"?" + runs)) {
            background(() -> {
                app.simulations.delete(app.user(), row.id());
                return null;
            }, done -> refresh());
        }
    }
}

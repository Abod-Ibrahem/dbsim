package edu.najah.dbsim.ui;

import edu.najah.dbsim.service.SimulationRow;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.TableView;

/** All public simulations. */
public class TemplatesController extends Controller {

    @FXML private TableView<SimulationRow> table;
    @FXML private Button useButton;

    @Override
    protected void open() {
        Tables.column(table, "Name", 220, SimulationRow::name);
        Tables.column(table, "Description", 420, SimulationRow::description);
        Tables.column(table, "Transactions", 100, SimulationRow::transactions);
        Tables.column(table, "Author", 150, SimulationRow::owner);
        Tables.empty(table, "There are no templates yet.");
        Tables.enableForSelection(table, useButton);
        background(app.simulations::templates, rows -> table.getItems().setAll(rows));
    }

    /** Makes a private copy and opens it. */
    @FXML
    private void use() {
        int id = table.getSelectionModel().getSelectedItem().id();
        background(() -> app.simulations.copy(app.user(), id), this::editSimulation);
    }
}

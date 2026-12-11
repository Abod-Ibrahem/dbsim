package edu.najah.dbsim.ui;

import edu.najah.dbsim.service.DatabaseTools;
import edu.najah.dbsim.service.TableData;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;

/** Shows the views, functions and triggers of the database. */
public class DatabaseController extends Controller {

    @FXML private ComboBox<DatabaseTools.View> view;
    @FXML private TableView<List<String>> table;
    @FXML private ComboBox<DatabaseTools.Function> function;
    @FXML private ComboBox<Integer> functionId;
    @FXML private Button callButton;
    @FXML private Label functionSql;
    @FXML private Label functionResult;
    @FXML private ComboBox<Integer> runId;
    @FXML private Button tryButton;
    @FXML private Label triggerResult;

    @Override
    protected void open() {
        view.getItems().setAll(DatabaseTools.View.values());
        function.getItems().setAll(DatabaseTools.Function.values());
        callButton.disableProperty().bind(functionId.valueProperty().isNull());
        tryButton.disableProperty().bind(runId.valueProperty().isNull());
        Tables.empty(table, "There are no rows that you may see.");
        view.setValue(DatabaseTools.View.EXECUTION_SUMMARY);
        function.setValue(DatabaseTools.Function.HEALTH_SCORE);
        showView();
        chooseFunction();
        background(() -> app.databaseTools.ids(app.user(), DatabaseTools.View.EXECUTION_SUMMARY), ids -> fill(runId, ids));
    }

    private static void fill(ComboBox<Integer> box, List<Integer> ids) {
        box.getItems().setAll(ids);
        box.setValue(ids.isEmpty() ? null : ids.getFirst());
    }

    @FXML
    private void showView() {
        DatabaseTools.View chosen = view.getValue();
        background(() -> app.databaseTools.show(app.user(), chosen), this::fillTable);
    }

    private void fillTable(TableData data) {
        table.getItems().clear();
        table.getColumns().clear();
        for (int i = 0; i < data.columns().size(); i++) {
            int column = i;
            Tables.column(table, data.columns().get(i), 130, row -> row.get(column)).setSortable(false);
        }
        table.getItems().setAll(data.rows());
    }

    @FXML
    private void chooseFunction() {
        DatabaseTools.Function chosen = function.getValue();
        functionSql.setText(chosen.sql());
        functionResult.setText("");
        background(() -> app.databaseTools.ids(app.user(), chosen.source()), ids -> fill(functionId, ids));
    }

    @FXML
    private void callFunction() {
        DatabaseTools.Function chosen = function.getValue();
        int id = functionId.getValue();
        background(() -> app.databaseTools.call(app.user(), chosen, id),
                value -> functionResult.setText(chosen + "(" + id + ") = " + value));
    }

    @FXML
    private void tryTrigger() {
        int id = runId.getValue();
        background(() -> app.databaseTools.tryToChangeAnEvent(app.user(), id), triggerResult::setText);
    }
}

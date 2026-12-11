package edu.najah.dbsim.ui;

import edu.najah.dbsim.service.SimulationDraft;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

/** Creates or changes a simulation. */
public class EditorController extends Controller {

    @FXML private Label title;
    @FXML private TextField name;
    @FXML private TextField description;
    @FXML private CheckBox isPublic;
    @FXML private Button saveButton;

    private Integer simulationId;

    /** The id is null for a new simulation. */
    void setSimulation(Integer id) {
        simulationId = id;
    }

    @Override
    protected void open() {
        isPublic.setVisible(app.simulations.mayPublish(app.user()));
        if (simulationId != null) {
            title.setText("Edit simulation");
            saveButton.setDisable(true);
            background(() -> app.simulations.load(app.user(), simulationId), this::fill);
        }
    }

    private void fill(SimulationDraft draft) {
        name.setText(draft.name());
        description.setText(Format.text(draft.description()));
        isPublic.setSelected(draft.isPublic());
        saveButton.setDisable(draft.readOnly());
    }

    @FXML
    private void save() {
        SimulationDraft draft = new SimulationDraft(simulationId, name.getText(), description.getText(),
                isPublic.isSelected(), false);
        saveButton.setDisable(true);
        app.background(() -> app.simulations.save(app.user(), draft), id -> back(),
                () -> saveButton.setDisable(false));
    }

    @FXML
    private void back() {
        app.show("simulations");
    }
}

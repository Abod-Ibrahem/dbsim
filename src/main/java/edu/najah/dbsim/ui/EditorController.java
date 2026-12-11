package edu.najah.dbsim.ui;

import edu.najah.dbsim.engine.ItemDef;
import edu.najah.dbsim.engine.NaturalOrder;
import edu.najah.dbsim.engine.SimulationDef;
import edu.najah.dbsim.engine.SimulationValidator;
import edu.najah.dbsim.engine.TxnDef;
import edu.najah.dbsim.model.OpType;
import edu.najah.dbsim.service.SimulationDraft;
import java.util.List;
import java.util.Map;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;

/** Builds a simulation: items, transactions, and the schedule. */
public class EditorController extends Controller {

    @FXML private Label title;
    @FXML private HBox banner;
    @FXML private TextField name;
    @FXML private TextField description;
    @FXML private CheckBox isPublic;
    @FXML private TableView<ItemDef> itemTable;
    @FXML private Pane itemForm;
    @FXML private TextField itemKey;
    @FXML private TextField itemValue;
    @FXML private Button changeItemButton;
    @FXML private Button removeItemButton;
    @FXML private ListView<String> txnList;
    @FXML private Pane txnButtons;
    @FXML private Button removeTxnButton;
    @FXML private TableView<EditorModel.Step> schedule;
    @FXML private Pane stepForm;
    @FXML private ComboBox<String> stepTxn;
    @FXML private ComboBox<OpType> stepType;
    @FXML private ComboBox<String> stepItem;
    @FXML private TextField stepValue;
    @FXML private Button addStepButton;
    @FXML private Button changeStepButton;
    @FXML private Button upButton;
    @FXML private Button downButton;
    @FXML private Button removeStepButton;
    @FXML private Label problems;
    @FXML private Button saveButton;

    private final ObservableList<ItemDef> items = FXCollections.observableArrayList();
    private final ObservableList<String> labels = FXCollections.observableArrayList();
    private final ObservableList<EditorModel.Step> steps = FXCollections.observableArrayList();
    private final ObservableList<String> itemKeys = FXCollections.observableArrayList();
    private Integer simulationId;
    private Map<String, String> descriptions = Map.of();
    private boolean readOnly;
    private boolean dirty;

    /** The id is null for a new simulation. */
    void setSimulation(Integer id) {
        simulationId = id;
    }

    @Override
    protected void open() {
        Tables.column(itemTable, "Item", 90, ItemDef::key);
        Tables.column(itemTable, "Starting value", 160, ItemDef::value);
        Tables.empty(itemTable, "Add an item, such as A = 100.");
        Tables.empty(schedule, "Add transactions and operations.");
        itemTable.setItems(items);
        txnList.setItems(labels);
        schedule.setItems(steps);
        stepTxn.setItems(labels);
        stepItem.setItems(itemKeys);
        stepType.getItems().setAll(OpType.READ, OpType.WRITE, OpType.COMMIT, OpType.ABORT);
        stepType.setValue(OpType.READ);
        isPublic.setVisible(app.simulations.mayPublish(app.user()));
        isPublic.setManaged(isPublic.isVisible());
        enableButtons();
        fillFormsFromSelection();
        if (simulationId == null) {
            labels.setAll("T1", "T2");
            items.setAll(new ItemDef("A", "100"));
            start();
        } else {
            saveButton.setDisable(true);
            background(() -> app.simulations.load(app.user(), simulationId), this::fill);
        }
    }

    private void enableButtons() {
        removeItemButton.disableProperty().bind(itemTable.getSelectionModel().selectedItemProperty().isNull());
        changeItemButton.disableProperty().bind(itemTable.getSelectionModel().selectedItemProperty().isNull());
        removeTxnButton.disableProperty().bind(txnList.getSelectionModel().selectedItemProperty().isNull());

        var selectedStep = schedule.getSelectionModel().selectedIndexProperty();
        BooleanBinding noItem = stepType.valueProperty().isEqualTo(OpType.COMMIT)
                .or(stepType.valueProperty().isEqualTo(OpType.ABORT));
        BooleanBinding noValue = stepType.valueProperty().isNotEqualTo(OpType.WRITE);
        stepItem.disableProperty().bind(noItem);
        stepValue.disableProperty().bind(noValue);
        BooleanBinding incomplete = stepTxn.valueProperty().isNull()
                .or(noItem.not().and(stepItem.valueProperty().isNull()))
                .or(noValue.not().and(stepValue.textProperty().isEmpty()));
        addStepButton.disableProperty().bind(incomplete);
        changeStepButton.disableProperty().bind(incomplete.or(selectedStep.lessThan(0)));
        removeStepButton.disableProperty().bind(selectedStep.lessThan(0));
        upButton.disableProperty().bind(selectedStep.lessThan(1));
        downButton.disableProperty().bind(selectedStep.lessThan(0)
                .or(selectedStep.greaterThanOrEqualTo(Bindings.size(steps).subtract(1))));
    }

    /** Clicking a row copies it into the form below, to change it or add a similar one. */
    private void fillFormsFromSelection() {
        itemTable.getSelectionModel().selectedItemProperty().addListener((o, old, item) -> {
            if (item != null) {
                itemKey.setText(item.key());
                itemValue.setText(item.value());
            }
        });
        schedule.getSelectionModel().selectedItemProperty().addListener((o, old, step) -> {
            if (step != null) {
                stepTxn.setValue(step.txn());
                stepType.setValue(step.type());
                if (step.item() != null) {
                    stepItem.setValue(step.item());
                }
                stepValue.setText(Format.text(step.value()));
            }
        });
    }

    private void fill(SimulationDraft draft) {
        title.setText(draft.readOnly() ? "View simulation" : "Edit simulation");
        name.setText(draft.name());
        description.setText(Format.text(draft.description()));
        isPublic.setSelected(draft.isPublic());
        descriptions = draft.descriptions();
        items.setAll(draft.definition().items());
        labels.setAll(draft.definition().transactions().stream().map(TxnDef::label).toList());
        steps.setAll(EditorModel.steps(draft.definition()));
        readOnly = draft.readOnly();
        banner.setVisible(readOnly);
        banner.setManaged(readOnly);
        for (Pane form : List.of(itemForm, txnButtons, stepForm)) {
            form.setVisible(!readOnly);
            form.setManaged(!readOnly);
        }
        name.setEditable(!readOnly);
        description.setEditable(!readOnly);
        isPublic.setDisable(readOnly);
        saveButton.setVisible(!readOnly);
        saveButton.setManaged(!readOnly);
        start();
    }

    /** From now on, every change is checked and remembered. */
    private void start() {
        changed();
        dirty = false;
        saveButton.setDisable(false);
        items.addListener((ListChangeListener<ItemDef>) change -> changed());
        labels.addListener((ListChangeListener<String>) change -> changed());
        steps.addListener((ListChangeListener<EditorModel.Step>) change -> changed());
        name.textProperty().addListener((o, old, text) -> dirty = true);
        description.textProperty().addListener((o, old, text) -> dirty = true);
        isPublic.selectedProperty().addListener((o, old, selected) -> dirty = true);
    }

    private void changed() {
        dirty = true;
        List<String> keys = items.stream().map(ItemDef::key).toList();
        if (!keys.equals(itemKeys)) {
            itemKeys.setAll(keys);
        }
        if (stepTxn.getValue() == null && !labels.isEmpty()) {
            stepTxn.setValue(labels.getFirst());
        }
        if (stepItem.getValue() == null && !itemKeys.isEmpty()) {
            stepItem.setValue(itemKeys.getFirst());
        }
        List<String> columns = schedule.getColumns().stream().skip(1).map(c -> c.getText()).toList();
        if (schedule.getColumns().isEmpty() || !columns.equals(labels)) {
            Tables.schedule(schedule, List.copyOf(labels), EditorModel.Step::txn, EditorModel.Step::toString);
        }
        List<String> found = SimulationValidator.check(definition());
        problems.setText(found.isEmpty() ? "✓ The simulation is complete." : "⚠ " + String.join("\n⚠ ", found));
        problems.getStyleClass().removeAll("good", "bad");
        problems.getStyleClass().add(found.isEmpty() ? "good" : "bad");
    }

    private SimulationDef definition() {
        return EditorModel.definition(items, labels, steps);
    }

    // ---- Items ----

    @FXML
    private void addItem() {
        items.add(typedItem());
        itemKey.clear();
        itemValue.clear();
    }

    /** Operations that use the item follow it when it gets a new name. */
    @FXML
    private void changeItem() {
        int index = itemTable.getSelectionModel().getSelectedIndex();
        String oldKey = items.get(index).key();
        ItemDef item = typedItem();
        items.set(index, item);
        steps.replaceAll(s -> oldKey.equals(s.item())
                ? new EditorModel.Step(s.txn(), s.type(), item.key(), s.value()) : s);
    }

    private ItemDef typedItem() {
        return new ItemDef(itemKey.getText().trim(), EditorModel.json(itemValue.getText()));
    }

    @FXML
    private void removeItem() {
        items.remove(itemTable.getSelectionModel().getSelectedIndex());
    }

    // ---- Transactions ----

    @FXML
    private void addTxn() {
        labels.add(EditorModel.nextLabel("T", labels));
        labels.sort(NaturalOrder.LABELS);
    }

    @FXML
    private void removeTxn() {
        String label = txnList.getSelectionModel().getSelectedItem();
        steps.removeIf(step -> step.txn().equals(label));
        labels.remove(label);
    }

    // ---- Schedule ----

    /** Adds the operation after the selected one, or at the end. */
    @FXML
    private void addStep() {
        int selected = schedule.getSelectionModel().getSelectedIndex();
        int index = selected < 0 ? steps.size() : selected + 1;
        EditorModel.Step step = typedStep();
        steps.add(index, step);
        select(index);
    }

    @FXML
    private void changeStep() {
        int index = schedule.getSelectionModel().getSelectedIndex();
        steps.set(index, typedStep());
        select(index);
    }

    private EditorModel.Step typedStep() {
        OpType type = stepType.getValue();
        boolean usesItem = type == OpType.READ || type == OpType.WRITE;
        return new EditorModel.Step(stepTxn.getValue(), type, usesItem ? stepItem.getValue() : null,
                type == OpType.WRITE ? EditorModel.json(stepValue.getText()) : null);
    }

    @FXML
    private void removeStep() {
        steps.remove(schedule.getSelectionModel().getSelectedIndex());
    }

    @FXML
    private void moveUp() {
        move(-1);
    }

    @FXML
    private void moveDown() {
        move(1);
    }

    private void move(int by) {
        int index = schedule.getSelectionModel().getSelectedIndex();
        EditorModel.Step step = steps.remove(index);
        steps.add(index + by, step);
        select(index + by);
    }

    private void select(int index) {
        schedule.getSelectionModel().clearAndSelect(index);
        schedule.scrollTo(Math.max(0, index - 3));
    }

    // ---- Saving ----

    @FXML
    private void save() {
        SimulationDraft draft = new SimulationDraft(simulationId, name.getText(), description.getText(),
                isPublic.isSelected(), definition(), descriptions, false);
        saveButton.setDisable(true);
        app.background(() -> app.simulations.save(app.user(), draft), id -> {
            dirty = false;
            app.show("simulations");
        }, () -> saveButton.setDisable(false));
    }

    @FXML
    private void duplicate() {
        background(() -> app.simulations.copy(app.user(), simulationId), this::editSimulation);
    }

    @FXML
    private void run() {
        startRun(simulationId);
    }

    @FXML
    private void cancel() {
        app.show("simulations");
    }

    @Override
    protected boolean mayLeave() {
        return readOnly || !dirty || app.confirm("Leave without saving your changes?");
    }
}

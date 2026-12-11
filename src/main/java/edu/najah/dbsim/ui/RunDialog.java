package edu.najah.dbsim.ui;

import edu.najah.dbsim.engine.RunSettings;
import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.IsolationLevel;
import java.util.List;
import java.util.Optional;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;
import javafx.util.StringConverter;

/** Asks how to run a simulation, and shows only combinations that are possible. */
final class RunDialog {

    private RunDialog() {
    }

    static Optional<RunSettings> ask(Window owner) {
        ComboBox<ConcurrencyMode> mode = combo();
        ComboBox<IsolationLevel> isolation = combo();
        ComboBox<DeadlockPolicy> policy = combo();
        mode.valueProperty().addListener((o, old, value) -> {
            choices(isolation, RunSettings.isolationLevels(value));
            choices(policy, RunSettings.policies(value));
        });
        choices(mode, RunSettings.modes());

        Label help = new Label();
        help.setWrapText(true);
        help.setMaxWidth(380);
        help.setMinHeight(110);
        help.getStyleClass().add("hint");
        Runnable explain = () -> help.setText(explain(mode.getValue()) + "\n" + explain(isolation.getValue()) + "\n"
                + explain(policy.getValue()));
        mode.setOnAction(e -> explain.run());
        isolation.setOnAction(e -> explain.run());
        policy.setOnAction(e -> explain.run());
        explain.run();

        GridPane grid = new GridPane(12, 10);
        grid.setPadding(new Insets(16));
        grid.addRow(0, new Label("Mode"), mode);
        grid.addRow(1, new Label("Isolation level"), isolation);
        grid.addRow(2, new Label("Deadlocks"), policy);
        grid.add(help, 0, 3, 2, 1);

        ButtonType start = new ButtonType("Start", ButtonBar.ButtonData.OK_DONE);
        Dialog<RunSettings> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Run a simulation");
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().setAll(start, ButtonType.CANCEL);
        dialog.setResultConverter(button -> button == start
                ? new RunSettings(mode.getValue(), isolation.getValue(), policy.getValue()) : null);
        return dialog.showAndWait();
    }

    private static <E extends Enum<E>> ComboBox<E> combo() {
        ComboBox<E> combo = new ComboBox<>();
        combo.setPrefWidth(260);
        combo.setConverter(new StringConverter<>() {
            @Override
            public String toString(E value) {
                return value == null ? "" : Format.name(value);
            }

            @Override
            public E fromString(String text) {
                return null;
            }
        });
        return combo;
    }

    private static <E> void choices(ComboBox<E> combo, List<E> values) {
        combo.getItems().setAll(values);
        combo.setValue(values.getFirst());
        combo.setDisable(values.size() == 1);
    }

    private static String explain(Enum<?> choice) {
        if (choice == null) {
            return "";
        }
        return switch (choice.name()) {
            case "STRICT_2PL" -> "• Strict 2PL: transactions lock items and keep the locks until they end.";
            case "MVCC_SI" -> "• MVCC: every write makes a new version, and reads never wait.";
            case "SERIALIZABLE" -> "• Serializable: reads keep their lock, so no anomalies are possible.";
            case "READ_COMMITTED" -> "• Read Committed: reads see only committed data, but may see it change.";
            case "READ_UNCOMMITTED" -> "• Read Uncommitted: reads take no lock, so they may see dirty data.";
            case "SNAPSHOT" -> "• Snapshot: a transaction sees the data as it was when it began.";
            case "DETECT_YOUNGEST" -> "• A deadlock is found and broken by aborting the youngest transaction.";
            case "WAIT_DIE" -> "• Wait-Die: an older transaction waits, a younger one aborts.";
            case "WOUND_WAIT" -> "• Wound-Wait: an older transaction aborts the younger one, a younger one waits.";
            default -> "";
        };
    }
}

package edu.najah.dbsim.ui;

import edu.najah.dbsim.engine.Analysis;
import edu.najah.dbsim.engine.EngineEvent;
import edu.najah.dbsim.engine.EngineState;
import edu.najah.dbsim.engine.OpRef;
import edu.najah.dbsim.engine.TxnDef;
import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.TxnStatus;
import edu.najah.dbsim.service.RunSession;
import java.util.List;
import java.util.stream.Collectors;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.StackPane;

/** Runs a simulation step by step. */
public class RunController extends Controller {

    private record EventRow(int step, EngineEvent event) {
    }

    @FXML private Label title;
    @FXML private Label settings;
    @FXML private Label stepLabel;
    @FXML private Button nextButton;
    @FXML private Button endButton;
    @FXML private Button detailsButton;
    @FXML private TableView<OpRef> schedule;
    @FXML private TableView<EngineState.Txn> transactions;
    @FXML private Label dataTitle;
    @FXML private TableView<EngineState.Lock> locks;
    @FXML private TableView<EngineState.Version> versions;
    @FXML private TableView<EventRow> events;
    @FXML private StackPane graphPane;
    @FXML private Label result;

    private final GraphCanvas graph = new GraphCanvas();
    private RunSession session;
    private EngineState state;
    private boolean left;

    void setSession(RunSession session) {
        this.session = session;
    }

    @Override
    protected void open() {
        title.setText(session.simulationName());
        settings.setText(Format.name(session.settings().mode()) + "  ·  "
                + Format.name(session.settings().isolation()) + "  ·  "
                + Format.name(session.settings().deadlockPolicy()));

        Tables.schedule(schedule, session.definition().transactions().stream().map(TxnDef::label).toList(),
                OpRef::txn, ref -> session.definition().operation(ref).toString());
        Tables.column(schedule, "", 90, this::progress).setSortable(false);
        schedule.getItems().setAll(session.definition().schedule());

        Tables.column(transactions, "Transaction", 90, EngineState.Txn::label);
        Tables.column(transactions, "Status", 100, t -> Format.name(t.status()));
        Tables.column(transactions, "Start", 50, t -> Format.text(t.startTs()));
        Tables.column(transactions, "Commit", 60, t -> Format.text(t.commitTs()));
        Tables.column(transactions, "Note", 180, RunController::note);

        // MVCC uses versions in place of locks.
        boolean mvcc = session.settings().mode() == ConcurrencyMode.MVCC_SI;
        dataTitle.setText(mvcc ? "Versions" : "Locks");
        locks.setVisible(!mvcc);
        versions.setVisible(mvcc);
        Tables.column(locks, "Item", 60, EngineState.Lock::item);
        Tables.column(locks, "Value", 80, lock -> state.values().get(lock.item()));
        Tables.column(locks, "Held by", 130, lock -> lock.holders().entrySet().stream()
                .map(e -> e.getKey() + " (" + e.getValue() + ")").collect(Collectors.joining(", ")));
        Tables.column(locks, "Waiting", 130, lock -> lock.queue().stream()
                .map(r -> r.txn() + " (" + r.mode() + ")").collect(Collectors.joining(", ")));

        Tables.column(versions, "Item", 60, EngineState.Version::item);
        Tables.column(versions, "Version", 70, EngineState.Version::number);
        Tables.column(versions, "Value", 90, EngineState.Version::value);
        Tables.column(versions, "Written by", 90, RunController::writer);
        Tables.column(versions, "Status", 150, RunController::versionStatus);

        Tables.column(events, "Step", 50, EventRow::step);
        Tables.column(events, "Type", 140, row -> Format.name(row.event().type()));
        Tables.column(events, "What happened", 560, row -> row.event().message());
        Tables.empty(events, "Press Next step.");
        highlightNewEvents();

        graphPane.getChildren().add(graph);
        graph.widthProperty().bind(graphPane.widthProperty());
        graph.heightProperty().bind(graphPane.heightProperty());
        show(session.state());
        enableButtons(true);
    }

    private void highlightNewEvents() {
        events.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(EventRow row, boolean empty) {
                super.updateItem(row, empty);
                getStyleClass().remove("new-event");
                if (!empty && row.step() == state.step()) {
                    getStyleClass().add("new-event");
                }
            }
        });
    }

    private static String note(EngineState.Txn txn) {
        if (txn.abortReason() != null) {
            return txn.abortReason();
        }
        return txn.waitingFor().isEmpty() ? "" : "waits for " + String.join(", ", txn.waitingFor());
    }

    static String writer(EngineState.Version version) {
        return version.writer() == null ? "start" : version.writer();
    }

    static String versionStatus(EngineState.Version version) {
        if (version.aborted()) {
            return "aborted";
        }
        return version.commitTs() == null ? "not committed"
                : version.number() == 0 ? "committed" : "committed in step " + version.commitTs();
    }

    /** How far the run is with this operation. */
    private String progress(OpRef ref) {
        EngineState.Txn txn = state.transaction(ref.txn());
        if (ref.seq() < txn.nextSeq()) {
            return "✓ done";
        }
        if (txn.status() == TxnStatus.ABORTED) {
            return "✕ skipped";
        }
        return ref.seq() == txn.nextSeq() && txn.status() == TxnStatus.BLOCKED ? "… waits" : "";
    }

    private void show(EngineState newState) {
        state = newState;
        stepLabel.setText("Step " + state.step());
        schedule.refresh();
        transactions.getItems().setAll(state.transactions());
        locks.getItems().setAll(state.locks());
        versions.getItems().setAll(state.versions());
        graph.show(state);
        Analysis analysis = session.analysis();
        result.setVisible(analysis != null);
        result.setManaged(analysis != null);
        if (analysis != null) {
            result.setText(describe(analysis));
            result.getStyleClass().removeAll("good", "bad");
            result.getStyleClass().add(analysis.serializable() && analysis.anomalies().isEmpty() ? "good" : "bad");
        }
    }

    private String describe(Analysis analysis) {
        String values = state.values().entrySet().stream().map(e -> e.getKey() + " = " + e.getValue())
                .collect(Collectors.joining(", "));
        String serializable = analysis.serializable()
                ? "✓ Serializable" + (analysis.serialOrder().size() < 2 ? ""
                        : ", same as " + String.join(" then ", analysis.serialOrder()))
                : "✕ Not serializable";
        String anomalies = analysis.anomalies().isEmpty() ? "No anomalies"
                : "Anomalies: " + analysis.anomalies().stream().map(a -> a.name().toLowerCase())
                        .distinct().collect(Collectors.joining(", "));
        String conflicts = analysis.conflicts().isEmpty() ? "" : "\nConflict graph: " + analysis.conflicts().stream()
                .map(e -> e.from() + " → " + e.to() + " (" + e.type() + " on " + e.item() + ")")
                .collect(Collectors.joining(", "));
        return serializable + "   ·   " + anomalies + "   ·   Recoverability: " + analysis.recoverability() + "\n" + outcome(state) + "\nFinal values: " + values + conflicts;
    }

    private static String outcome(EngineState state) {
        String outcome = state.transactions().stream()
                .map(t -> t.label() + (t.status() == TxnStatus.COMMITTED ? " committed" : " aborted (" + t.abortReason() + ")"))
                .collect(Collectors.joining(", "));
        int deadlocks = state.deadlocks().size();
        return "Finished after " + state.step() + " steps   ·   " + outcome + "   ·   "
                + (deadlocks == 0 ? "No deadlocks" : deadlocks == 1 ? "1 deadlock" : deadlocks + " deadlocks");
    }

    private void enableButtons(boolean enabled) {
        boolean finished = state.finished();
        nextButton.setDisable(!enabled || finished);
        endButton.setDisable(!enabled || finished);
        detailsButton.setDisable(!enabled || state.step() == 0);
    }

    @FXML
    private void nextStep() {
        step(false);
    }

    @FXML
    private void runToEnd() {
        step(true);
    }

    /** Runs a step in the background. Every step is saved before it is shown. */
    private void step(boolean untilTheEnd) {
        enableButtons(false);
        app.background(session::step, step -> {
            List<EventRow> rows = step.events().stream().map(e -> new EventRow(step.state().step(), e)).toList();
            events.getItems().addAll(rows);
            show(step.state());
            events.refresh();
            events.scrollTo(events.getItems().size() - 1);
            if (untilTheEnd && !step.state().finished() && !left) {
                step(true);
            } else {
                enableButtons(true);
            }
        }, () -> {
            if (!untilTheEnd || state.finished()) {
                enableButtons(true);
            }
        });
    }

    @FXML
    private void details() {
        showRun(session.runId());
    }

    @FXML
    private void back() {
        app.show("runs");
    }

    @Override
    protected boolean mayLeave() {
        left = true;
        return true;
    }
}

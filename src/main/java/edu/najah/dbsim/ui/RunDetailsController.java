package edu.najah.dbsim.ui;

import edu.najah.dbsim.service.RunDetails;
import edu.najah.dbsim.service.RunRow;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;

/** One saved run. */
public class RunDetailsController extends Controller {

    @FXML private Label title;
    @FXML private Label summary;
    @FXML private TableView<RunDetails.Txn> transactions;
    @FXML private TableView<RunDetails.Event> events;
    @FXML private TableView<RunDetails.Deadlock> deadlocks;
    @FXML private TableView<RunDetails.AnomalyRow> anomalies;

    private int runId;

    void setRun(int id) {
        runId = id;
    }

    @Override
    protected void open() {
        Tables.column(transactions, "Transaction", 100, RunDetails.Txn::label);
        Tables.column(transactions, "Status", 110, t -> Format.name(t.status()));
        Tables.column(transactions, "Start step", 80, RunDetails.Txn::startTs);
        Tables.column(transactions, "Commit step", 90, t -> Format.text(t.commitTs()));
        Tables.column(transactions, "Abort reason", 180, t -> Format.text(t.abortReason()));
        Tables.column(events, "Step", 60, RunDetails.Event::step);
        Tables.column(events, "Transaction", 90, e -> Format.text(e.txn()));
        Tables.column(events, "Type", 150, e -> Format.name(e.type()));
        Tables.column(events, "What happened", 620, RunDetails.Event::message);
        Tables.column(deadlocks, "Step", 60, RunDetails.Deadlock::step);
        Tables.column(deadlocks, "Cycle", 140, RunDetails.Deadlock::cycle);
        Tables.column(deadlocks, "Aborted", 80, d -> Format.text(d.victim()));
        Tables.column(anomalies, "Type", 90, RunDetails.AnomalyRow::phenomenon);
        Tables.column(anomalies, "Description", 380, RunDetails.AnomalyRow::description);
        Tables.column(anomalies, "Transactions", 200, RunDetails.AnomalyRow::members);
        Tables.empty(transactions, "The run has not started.");
        Tables.empty(events, "No events were saved for this run.");
        Tables.empty(deadlocks, "No deadlocks.");
        Tables.empty(anomalies, "No anomalies.");
        background(() -> app.runQueries.details(app.user(), runId), this::fill);
    }

    private void fill(RunDetails details) {
        RunRow run = details.run();
        title.setText("Run " + run.id() + ": " + run.simulation());
        String progress = run.startedAt() == null ? "Not started yet   ·   made by " + run.startedBy()
                : Format.name(run.status()) + " after " + run.steps() + " steps   ·   started by " + run.startedBy()
                + " " + Format.date(run.startedAt());
        summary.setText(Format.name(run.mode()) + "   ·   " + Format.name(run.isolation()) + "   ·   "
                + Format.name(run.policy()) + "\n" + progress + "\nSerializable: " + run.serializableText()
                + "   ·   Commits: " + run.commits() + "   ·   Aborts: " + run.aborts() + "   ·   Lock waits: "
                + run.waits());
        // Not in the database: the run is repeated to find it.
        background(() -> app.runs.recoverability(app.user(), runId),
                text -> summary.setText(summary.getText() + "   ·   Recoverability: " + text));
        transactions.getItems().setAll(details.transactions());
        events.getItems().setAll(details.events());
        deadlocks.getItems().setAll(details.deadlocks());
        anomalies.getItems().setAll(details.anomalies());
    }

    @FXML
    private void pdf() {
        runPdf(runId);
    }

    @FXML
    private void back() {
        app.show("runs");
    }
}

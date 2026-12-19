package edu.najah.dbsim.ui;

import java.util.function.Consumer;
import java.util.function.Supplier;

public abstract class Controller {

    protected AppContext app;

    protected void open() {
    }

    protected boolean mayLeave() {
        return true;
    }

    protected <T> void background(Supplier<T> work, Consumer<T> done) {
        app.background(work, done, () -> { });
    }

    protected void startRun(int simulationId) {
        RunDialog.ask(app.stage()).ifPresent(settings -> background(
                () -> app.runs.start(app.user(), simulationId, settings),
                session -> app.<RunController>show("run", c -> c.setSession(session))));
    }

    protected void continueRun(int runId) {
        background(() -> app.runs.resume(app.user(), runId),
                session -> app.<RunController>show("run", c -> c.setSession(session)));
    }

    protected void editSimulation(Integer simulationId) {
        app.<EditorController>show("editor", editor -> editor.setSimulation(simulationId));
    }

    protected void showRun(int runId) {
        app.<RunDetailsController>show("run_details", details -> details.setRun(runId));
    }

    protected void runPdf(int runId) {
        background(() -> app.reports.runPdf(app.user(), runId), app::openFile);
    }
}

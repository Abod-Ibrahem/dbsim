package edu.najah.dbsim.ui;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** The base of all screens. */
public abstract class Controller {

    protected AppContext app;

    /** Called when the screen is ready to be shown. */
    protected void open() {
    }

    /** Called before another screen is shown. Return false to stay here. */
    protected boolean mayLeave() {
        return true;
    }

    /** Runs slow work without freezing the window, then gives the result to done. Errors are shown to the user. */
    protected <T> void background(Supplier<T> work, Consumer<T> done) {
        app.background(work, done, () -> { });
    }

    /** Asks for the settings, starts a run and opens it. */
    protected void startRun(int simulationId) {
        RunDialog.ask(app.stage()).ifPresent(settings -> background(
                () -> app.runs.start(app.user(), simulationId, settings),
                session -> app.<RunController>show("run", c -> c.setSession(session))));
    }

    /** Opens an unfinished run again. */
    protected void continueRun(int runId) {
        background(() -> app.runs.resume(app.user(), runId),
                session -> app.<RunController>show("run", c -> c.setSession(session)));
    }

    /** Opens the editor. The id is null for a new simulation. */
    protected void editSimulation(Integer simulationId) {
        app.<EditorController>show("editor", editor -> editor.setSimulation(simulationId));
    }

    /** Opens a saved run. */
    protected void showRun(int runId) {
        app.<RunDetailsController>show("run_details", details -> details.setRun(runId));
    }

    /** Makes the PDF of a run and opens it. */
    protected void runPdf(int runId) {
        background(() -> app.reports.runPdf(app.user(), runId), app::openFile);
    }
}

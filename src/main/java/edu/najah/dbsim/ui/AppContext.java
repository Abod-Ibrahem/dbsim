package edu.najah.dbsim.ui;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.db.DbConfig;
import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.UserRole;
import edu.najah.dbsim.service.AdminService;
import edu.najah.dbsim.service.AuditService;
import edu.najah.dbsim.service.AuthService;
import edu.najah.dbsim.service.DatabaseTools;
import edu.najah.dbsim.service.Errors;
import edu.najah.dbsim.service.ReportService;
import edu.najah.dbsim.service.RunQueries;
import edu.najah.dbsim.service.RunService;
import edu.najah.dbsim.service.SimulationService;
import edu.najah.dbsim.service.UserException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.application.HostServices;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.concurrent.Task;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.layout.Region;
import javafx.stage.Stage;

/** What all screens share: the services, the logged-in user, moving between screens, and background work. */
public class AppContext {

    final AuthService auth;
    final SimulationService simulations;
    final RunService runs;
    final RunQueries runQueries;
    final AuditService audits;
    final ReportService reports;
    final DatabaseTools databaseTools;
    final AdminService admin;

    private final Jpa jpa;
    private final Stage stage;
    private final HostServices hostServices;
    /** One thread, so that work is done in the order it was started. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "background-work");
        thread.setDaemon(true);
        return thread;
    });

    private final ReadOnlyIntegerWrapper runningTasks = new ReadOnlyIntegerWrapper();

    private AppUser user;
    private MainController main;
    /** The screen next to the menu. */
    private Controller current;

    public AppContext(DbConfig config, Stage stage, HostServices hostServices) {
        this.stage = stage;
        this.hostServices = hostServices;
        jpa = new Jpa(config);
        auth = new AuthService(jpa);
        admin = new AdminService(jpa);
        simulations = new SimulationService(jpa);
        Database database = new Database(config);
        runs = new RunService(jpa, database);
        runQueries = new RunQueries(database);
        audits = new AuditService(jpa, database);
        reports = new ReportService(database, runQueries, audits, runs);
        databaseTools = new DatabaseTools(database);
        stage.setTitle("DBSim");
        stage.setMinWidth(1000);
        stage.setMinHeight(680);
        stage.setOnCloseRequest(event -> {
            if (!mayLeave()) {
                event.consume();
            }
        });
    }

    public void close() {
        worker.shutdownNow();
        jpa.close();
    }

    /** The person who is logged in, or null. */
    AppUser user() {
        return user;
    }

    Stage stage() {
        return stage;
    }

    /** Greater than 0 while something runs in the background. */
    ReadOnlyIntegerProperty runningTasks() {
        return runningTasks.getReadOnlyProperty();
    }

    // ---- Moving between screens ----

    public void showLogin() {
        user = null;
        main = null;
        current = null;
        setRoot(load("login").getRoot());
        stage.show();
    }

    void showRegister() {
        setRoot(load("register").getRoot());
    }

    /** Remembers who is logged in until they log out. */
    void showMain(AppUser loggedIn) {
        user = loggedIn;
        FXMLLoader loader = load("main");
        main = loader.getController();
        setRoot(loader.getRoot());
        main.openFirst();
    }

    /** Shows a screen inside the main window, next to the menu. */
    void show(String screen) {
        show(screen, controller -> { });
    }

    /**
     * Shows a screen inside the main window, next to the menu.
     *
     * @param setup gives the screen what it needs, such as the simulation to show
     */
    <C extends Controller> void show(String screen, Consumer<C> setup) {
        if ("admin".equals(screen) && (user == null || user.getRole() != UserRole.ADMIN)) {
            showError(new UserException("Only administrators may use the admin panel."));
            return;
        }
        if (!mayLeave()) {
            return;
        }
        FXMLLoader loader = load(screen, setup);
        current = loader.getController();
        main.setContent(loader.getRoot());
        main.select(screen);
    }

    /** False if the user wants to stay on the open screen, for example to save first. */
    private boolean mayLeave() {
        return current == null || current.mayLeave();
    }

    void logout() {
        if (mayLeave()) {
            showLogin();
        }
    }

    private FXMLLoader load(String screen) {
        return load(screen, controller -> { });
    }

    private <C extends Controller> FXMLLoader load(String screen, Consumer<C> setup) {
        FXMLLoader loader = new FXMLLoader(AppContext.class.getResource("/ui/" + screen + ".fxml"));
        try {
            loader.load();
        } catch (IOException e) {
            throw new IllegalStateException("The screen " + screen + " cannot be opened", e);
        }
        C controller = loader.getController();
        if (controller != null) {
            controller.app = this;
            setup.accept(controller);
            controller.open();
        }
        return loader;
    }

    private void setRoot(Parent root) {
        if (stage.getScene() == null) {
            stage.setScene(new Scene(root, 1240, 800));
        } else {
            stage.getScene().setRoot(root);
        }
    }

    // ---- Background work and messages ----

    /**
     * Runs slow work without freezing the window. Errors are shown to the user.
     *
     * @param done  gets the result, on the screen thread
     * @param atEnd runs at the end, also after an error
     */
    <T> void background(Supplier<T> work, Consumer<T> done, Runnable atEnd) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() {
                return work.get();
            }
        };
        task.setOnSucceeded(event -> {
            runningTasks.set(runningTasks.get() - 1);
            try {
                done.accept(task.getValue());
            } finally {
                atEnd.run();
            }
        });
        task.setOnFailed(event -> {
            runningTasks.set(runningTasks.get() - 1);
            atEnd.run();
            showError(task.getException());
        });
        runningTasks.set(runningTasks.get() + 1);
        worker.execute(task);
    }

    void showError(Throwable error) {
        Alert alert = new Alert(Alert.AlertType.ERROR, Errors.message(error));
        alert.initOwner(stage);
        alert.setTitle("DBSim");
        alert.setHeaderText("This did not work");
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        alert.showAndWait();
    }

    boolean confirm(String question) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, question, ButtonType.YES, ButtonType.NO);
        alert.initOwner(stage);
        alert.setTitle("DBSim");
        alert.setHeaderText(null);
        return alert.showAndWait().orElse(ButtonType.NO) == ButtonType.YES;
    }

    /** Opens a file, such as a PDF, in the program the computer uses for it. */
    void openFile(Path file) {
        hostServices.showDocument(file.toUri().toString());
    }
}

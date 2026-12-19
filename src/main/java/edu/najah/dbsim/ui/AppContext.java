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
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "background-work");
        thread.setDaemon(true);
        return thread;
    });

    private final ReadOnlyIntegerWrapper runningTasks = new ReadOnlyIntegerWrapper();

    private AppUser user;
    private MainController main;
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

    AppUser user() {
        return user;
    }

    Stage stage() {
        return stage;
    }

    ReadOnlyIntegerProperty runningTasks() {
        return runningTasks.getReadOnlyProperty();
    }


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

    void showMain(AppUser loggedIn) {
        user = loggedIn;
        FXMLLoader loader = load("main");
        main = loader.getController();
        setRoot(loader.getRoot());
        main.openFirst();
    }

    void show(String screen) {
        show(screen, controller -> { });
    }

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

    void openFile(Path file) {
        hostServices.showDocument(file.toUri().toString());
    }
}

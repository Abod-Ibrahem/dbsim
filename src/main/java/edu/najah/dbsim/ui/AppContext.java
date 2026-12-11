package edu.najah.dbsim.ui;

import edu.najah.dbsim.db.DbConfig;
import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.service.AuthService;
import edu.najah.dbsim.service.Errors;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.concurrent.Task;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.layout.Region;
import javafx.stage.Stage;

/** What all screens share: the services, the logged-in user, moving between screens, and background work. */
public class AppContext {

    final AuthService auth;

    private final Jpa jpa;
    private final Stage stage;
    /** One thread, so that work is done in the order it was started. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "background-work");
        thread.setDaemon(true);
        return thread;
    });

    private final ReadOnlyIntegerWrapper runningTasks = new ReadOnlyIntegerWrapper();

    private AppUser user;
    private MainController main;

    public AppContext(DbConfig config, Stage stage) {
        this.stage = stage;
        jpa = new Jpa(config);
        auth = new AuthService(jpa);
        stage.setTitle("DBSim");
        stage.setMinWidth(1000);
        stage.setMinHeight(680);
    }

    public void close() {
        worker.shutdownNow();
        jpa.close();
    }

    /** The person who is logged in, or null. */
    AppUser user() {
        return user;
    }

    /** Greater than 0 while something runs in the background. */
    ReadOnlyIntegerProperty runningTasks() {
        return runningTasks.getReadOnlyProperty();
    }

    // ---- Moving between screens ----

    public void showLogin() {
        user = null;
        main = null;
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
        main.setContent(load(screen).getRoot());
        main.select(screen);
    }

    void logout() {
        showLogin();
    }

    private FXMLLoader load(String screen) {
        FXMLLoader loader = new FXMLLoader(AppContext.class.getResource("/ui/" + screen + ".fxml"));
        try {
            loader.load();
        } catch (IOException e) {
            throw new IllegalStateException("The screen " + screen + " cannot be opened", e);
        }
        Controller controller = loader.getController();
        if (controller != null) {
            controller.app = this;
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
}

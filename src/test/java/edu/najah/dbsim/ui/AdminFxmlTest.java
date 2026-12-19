package edu.najah.dbsim.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TabPane;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Load on the JavaFX thread to catch broken FXML properties and action handlers. No database needed. */
class AdminFxmlTest {

    @BeforeAll
    static void startJavaFx() throws Exception {
        CompletableFuture<Void> ready = new CompletableFuture<>();
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            ready.complete(null);
        });
        ready.get(15, TimeUnit.SECONDS);
    }

    @Test
    void adminScreenLoadsAtTheMinimumWindowSize() throws Exception {
        onFxThread(() -> {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ui/admin.fxml"));
            Parent root = loader.load();
            Scene scene = new Scene(root, 766, 620);
            scene.getStylesheets().add(getClass().getResource("/ui/app.css").toExternalForm());
            root.applyCss();
            root.layout();
            assertInstanceOf(AdminController.class, loader.getController());
            TabPane tabs = (TabPane) loader.getNamespace().get("tabs");
            assertEquals(3, tabs.getTabs().size());
            for (String id : new String[] {"refreshButton", "roleButton", "enableButton", "disableButton",
                    "openButton", "runButton", "deleteButton"}) {
                assertNotNull(((Button) loader.getNamespace().get(id)).getOnAction(), id);
            }
        });
    }

    @Test
    void adminNavigationStartsHiddenUntilTheRoleIsChecked() throws Exception {
        onFxThread(() -> {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ui/main.fxml"));
            loader.load();
            Button admin = (Button) loader.getNamespace().get("adminButton");
            assertFalse(admin.isVisible());
            assertFalse(admin.isManaged());
            assertEquals("admin", admin.getUserData());
        });
    }

    private static void onFxThread(FxAction action) throws Exception {
        CompletableFuture<Void> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                action.run();
                done.complete(null);
            } catch (Throwable error) {
                done.completeExceptionally(error);
            }
        });
        done.get(15, TimeUnit.SECONDS);
    }

    @FunctionalInterface
    private interface FxAction {
        void run() throws Exception;
    }
}

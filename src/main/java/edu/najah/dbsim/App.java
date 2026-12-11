package edu.najah.dbsim;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.db.DatabaseException;
import edu.najah.dbsim.db.DbConfig;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

public class App extends Application {

    @Override
    public void start(Stage stage) {
        try {
            new Database(DbConfig.load(DbConfig.DEFAULT_FILE)).check();
        } catch (DatabaseException e) {
            showError(e.getMessage());
            Platform.exit();
            return;
        }

        StackPane root = new StackPane();
        Scene scene = new Scene(root, 1000, 700);

        stage.setTitle("DBSim");
        stage.setScene(scene);
        stage.show();
    }

    private void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message);
        alert.setTitle("DBSim");
        alert.setHeaderText("DBSim cannot use the database");
        alert.showAndWait();
    }
}

package edu.najah.dbsim;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.db.DatabaseException;
import edu.najah.dbsim.db.DbConfig;
import edu.najah.dbsim.ui.AppContext;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

public class App extends Application {

    private AppContext context;

    @Override
    public void start(Stage stage) {
        try {
            DbConfig config = DbConfig.load(DbConfig.DEFAULT_FILE);
            new Database(config).check();
            context = new AppContext(config, stage, getHostServices());
        } catch (DatabaseException e) {
            showError(e.getMessage());
            Platform.exit();
            return;
        }
        context.showLogin();
    }

    @Override
    public void stop() {
        if (context != null) {
            context.close();
        }
    }

    private void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message);
        alert.setTitle("DBSim");
        alert.setHeaderText("DBSim cannot use the database");
        alert.showAndWait();
    }
}

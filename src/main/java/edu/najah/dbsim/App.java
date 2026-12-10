package edu.najah.dbsim;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

public class App extends Application {

    @Override
    public void start(Stage stage) {
        StackPane root = new StackPane();
        Scene scene = new Scene(root, 1000, 700);

        stage.setTitle("DBSim");
        stage.setScene(scene);
        stage.show();
    }
}

package edu.najah.dbsim.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Label;

/** What the user sees after logging in. */
public class MainController extends Controller {

    @FXML private Label userName;

    @Override
    protected void open() {
        userName.setText("Welcome, " + app.user().getFullName());
    }

    @FXML
    private void logout() {
        app.logout();
    }
}

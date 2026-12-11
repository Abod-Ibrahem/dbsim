package edu.najah.dbsim.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public class LoginController extends Controller {

    @FXML private TextField email;
    @FXML private PasswordField password;
    @FXML private Label message;
    @FXML private Button loginButton;

    @FXML
    private void login() {
        message.setText("");
        loginButton.setDisable(true);
        String typedEmail = email.getText();
        String typedPassword = password.getText();
        FormMessages.run(app, message, () -> app.auth.login(typedEmail, typedPassword), app::showMain,
                () -> loginButton.setDisable(false));
    }

    @FXML
    private void register() {
        app.showRegister();
    }
}

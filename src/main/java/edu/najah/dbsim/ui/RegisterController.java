package edu.najah.dbsim.ui;

import edu.najah.dbsim.model.AppUser;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public class RegisterController extends Controller {

    @FXML private TextField name;
    @FXML private TextField email;
    @FXML private PasswordField password;
    @FXML private PasswordField passwordAgain;
    @FXML private Label message;
    @FXML private Button registerButton;

    @FXML
    private void register() {
        if (!password.getText().equals(passwordAgain.getText())) {
            message.setText("The two passwords are not the same.");
            return;
        }
        message.setText("");
        registerButton.setDisable(true);
        String typedName = name.getText();
        String typedEmail = email.getText();
        String typedPassword = password.getText();
        FormMessages.run(app, message, () -> {
            AppUser user = app.auth.register(typedName, typedEmail, typedPassword);
            return app.auth.login(user.getEmail(), typedPassword);
        }, app::showMain, () -> registerButton.setDisable(false));
    }

    @FXML
    private void back() {
        app.showLogin();
    }
}

package edu.najah.dbsim.ui;

import edu.najah.dbsim.model.UserRole;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** The main window: the menu on the left and the open screen next to it. */
public class MainController extends Controller {

    @FXML private Label userName;
    @FXML private Label userRole;
    @FXML private VBox menu;
    @FXML private StackPane content;
    @FXML private ProgressBar busy;
    @FXML private Button adminButton;

    @Override
    protected void open() {
        userName.setText(app.user().getFullName());
        userRole.setText(Format.name(app.user().getRole()));
        adminButton.setVisible(app.user().getRole() == UserRole.ADMIN);
        adminButton.setManaged(adminButton.isVisible());
        busy.visibleProperty().bind(app.runningTasks().greaterThan(0));
    }

    /** The name of the screen is in the userData of each menu button. */
    @FXML
    private void openScreen(ActionEvent event) {
        app.show((String) ((Node) event.getSource()).getUserData());
    }

    void openFirst() {
        app.show(app.user().getRole() == UserRole.ADMIN ? "admin" : "templates");
    }

    void setContent(Node screen) {
        content.getChildren().setAll(screen);
    }

    /** Shows which menu item is open. */
    void select(String screen) {
        for (Node node : menu.getChildren()) {
            if (node instanceof Button button) {
                button.getStyleClass().remove("selected");
                if (screen.equals(button.getUserData())) {
                    button.getStyleClass().add("selected");
                }
            }
        }
    }

    @FXML
    private void logout() {
        app.logout();
    }
}

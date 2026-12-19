package edu.najah.dbsim.ui;

import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.UserRole;
import edu.najah.dbsim.service.AdminService.Panel;
import edu.najah.dbsim.service.AdminService.RuleRow;
import edu.najah.dbsim.service.AdminService.UserRow;
import edu.najah.dbsim.service.SimulationRow;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.util.StringConverter;

/** User roles, audit rule settings, and access to all simulations. */
public class AdminController extends Controller {

    @FXML private TabPane tabs;
    @FXML private Button refreshButton;
    @FXML private Label summary;
    @FXML private Label message;
    @FXML private TableView<UserRow> users;
    @FXML private ComboBox<UserRole> role;
    @FXML private Button roleButton;
    @FXML private TableView<RuleRow> rules;
    @FXML private Label ruleDescription;
    @FXML private Button enableButton;
    @FXML private Button disableButton;
    @FXML private TableView<SimulationRow> simulations;
    @FXML private Button openButton;
    @FXML private Button runButton;
    @FXML private Button deleteButton;

    private final BooleanProperty busy = new SimpleBooleanProperty();

    @Override
    protected void open() {
        tabs.disableProperty().bind(busy);
        refreshButton.disableProperty().bind(busy);

        Tables.column(users, "Name", 200, UserRow::name);
        Tables.column(users, "Email", 260, UserRow::email);
        Tables.column(users, "Role", 130, u -> Format.name(u.role()));
        Tables.column(users, "Joined", 150, u -> Format.date(u.createdAt()));
        Tables.empty(users, "No users found.");
        role.getItems().setAll(UserRole.values());
        role.setConverter(new StringConverter<>() {
            @Override public String toString(UserRole value) { return value == null ? "" : Format.name(value); }
            @Override public UserRole fromString(String value) { return UserRole.valueOf(value); }
        });
        users.getSelectionModel().selectedItemProperty().addListener((o, previous, selected) ->
                role.setValue(selected == null ? null : selected.role()));
        role.disableProperty().bind(users.getSelectionModel().selectedItemProperty().isNull());
        roleButton.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            UserRow selected = users.getSelectionModel().getSelectedItem();
            return selected == null || role.getValue() == null || selected.role() == role.getValue();
        }, users.getSelectionModel().selectedItemProperty(), role.valueProperty()));

        Tables.column(rules, "Code", 65, RuleRow::code);
        Tables.column(rules, "Rule", 250, RuleRow::title);
        Tables.column(rules, "Category", 115, r -> Format.name(r.category()));
        Tables.column(rules, "Severity", 90, r -> Format.name(r.severity()));
        Tables.column(rules, "Input level", 80, RuleRow::level);
        Tables.column(rules, "Status", 100, r -> r.enabled() ? "Enabled" : "Disabled");
        Tables.empty(rules, "No audit rules found. Load the sample database catalog first.");
        Tables.enableFor(enableButton, rules, r -> !r.enabled());
        Tables.enableFor(disableButton, rules, RuleRow::enabled);
        rules.getSelectionModel().selectedItemProperty().addListener((o, previous, selected) ->
                ruleDescription.setText(selected == null ? "Select a rule to read its description."
                        : selected.description()));

        Tables.column(simulations, "Name", 210, SimulationRow::name);
        Tables.column(simulations, "Owner", 160, SimulationRow::owner);
        Tables.column(simulations, "Public", 60, s -> s.isPublic() ? "Yes" : "No");
        Tables.column(simulations, "Transactions", 95, SimulationRow::transactions);
        Tables.column(simulations, "Runs", 55, SimulationRow::runs);
        Tables.column(simulations, "Last change", 150, s -> Format.date(s.updatedAt()));
        Tables.empty(simulations, "No simulations found.");
        Tables.enableForSelection(simulations, openButton, runButton, deleteButton);
        Tables.onDoubleClick(simulations, s -> editSimulation(s.id()));
        refresh();
    }

    @Override
    protected boolean mayLeave() {
        return !busy.get();
    }

    private <T> void work(Supplier<T> task, Consumer<T> done) {
        busy.set(true);
        message.setText("");
        app.background(task, done, () -> busy.set(false));
    }

    @FXML
    private void refresh() {
        AppUser actor = app.user();
        work(() -> app.admin.load(actor), this::fill);
    }

    private void fill(Panel panel) {
        UserRow user = users.getSelectionModel().getSelectedItem();
        RuleRow rule = rules.getSelectionModel().getSelectedItem();
        users.getItems().setAll(panel.users());
        rules.getItems().setAll(panel.rules());
        simulations.getItems().setAll(panel.simulations());
        if (user != null) {
            panel.users().stream().filter(u -> u.id() == user.id()).findFirst()
                    .ifPresent(u -> users.getSelectionModel().select(u));
        }
        if (rule != null) {
            panel.rules().stream().filter(r -> r.code().equals(rule.code())).findFirst()
                    .ifPresent(r -> rules.getSelectionModel().select(r));
        }
        summary.setText(panel.users().size() + " users  |  " + panel.rules().size() + " audit rules  |  "
                + panel.simulations().size() + " simulations");
    }

    @FXML
    private void changeRole() {
        UserRow selected = users.getSelectionModel().getSelectedItem();
        UserRole newRole = role.getValue();
        if (selected == null || newRole == null || selected.role() == newRole) {
            return;
        }
        AppUser actor = app.user();
        boolean signOut = selected.id() == actor.getUserId() && newRole != UserRole.ADMIN;
        if (!app.confirm("Change " + selected.name() + " from " + Format.name(selected.role()) + " to "
                + Format.name(newRole) + "?" + (signOut ? " You will be signed out." : ""))) {
            return;
        }
        work(() -> {
            app.admin.changeRole(actor, selected.id(), newRole);
            return signOut ? null : app.admin.load(actor);
        }, panel -> {
            if (signOut) {
                app.showLogin();
            } else {
                fill(panel);
                message.setText("Updated the role for " + selected.name() + ".");
            }
        });
    }

    @FXML
    private void enableRule() {
        setRuleEnabled(true);
    }

    @FXML
    private void disableRule() {
        setRuleEnabled(false);
    }

    private void setRuleEnabled(boolean enabled) {
        RuleRow selected = rules.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        AppUser actor = app.user();
        work(() -> {
            app.admin.setRuleEnabled(actor, selected.code(), enabled);
            return app.admin.load(actor);
        }, panel -> {
            fill(panel);
            message.setText(selected.code() + (enabled ? " enabled." : " disabled."));
        });
    }

    @FXML
    private void openSimulation() {
        SimulationRow selected = simulations.getSelectionModel().getSelectedItem();
        if (selected != null) {
            editSimulation(selected.id());
        }
    }

    @FXML
    private void runSimulation() {
        SimulationRow selected = simulations.getSelectionModel().getSelectedItem();
        if (selected != null) {
            startRun(selected.id());
        }
    }

    @FXML
    private void deleteSimulation() {
        SimulationRow selected = simulations.getSelectionModel().getSelectedItem();
        if (selected == null || !app.confirm("Delete \"" + selected.name() + "\" owned by " + selected.owner()
                + "? Its " + selected.runs() + " saved run(s) will also be deleted.")) {
            return;
        }
        AppUser actor = app.user();
        work(() -> {
            app.admin.load(actor);
            app.simulations.delete(actor, selected.id());
            return app.admin.load(actor);
        }, panel -> {
            fill(panel);
            message.setText("Deleted \"" + selected.name() + "\".");
        });
    }
}

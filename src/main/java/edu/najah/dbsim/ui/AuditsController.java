package edu.najah.dbsim.ui;

import edu.najah.dbsim.service.AuditRow;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.TableView;

/** The audits that the user may see. */
public class AuditsController extends Controller {

    @FXML private TableView<AuditRow> table;
    @FXML private Button openButton;

    @Override
    protected void open() {
        Tables.column(table, "Audit", 60, AuditRow::id);
        Tables.column(table, "Owner", 150, AuditRow::owner);
        Tables.column(table, "Date", 140, audit -> Format.date(audit.createdAt()));
        Tables.column(table, "Level", 60, AuditRow::level);
        Tables.column(table, "Status", 100, audit -> Format.name(audit.status()));
        Tables.column(table, "Score", 80, AuditRow::score);
        Tables.column(table, "Findings", 75, AuditRow::findings);
        Tables.column(table, "Critical", 70, AuditRow::critical);
        Tables.column(table, "Errors", 65, AuditRow::errors);
        Tables.column(table, "Warnings", 75, AuditRow::warnings);
        Tables.column(table, "Infos", 60, AuditRow::infos);
        Tables.column(table, "Open", 60, AuditRow::open);
        Tables.empty(table, "You have no audits.");
        Tables.enableForSelection(table, openButton);
        Tables.onDoubleClick(table, this::show);
        background(() -> app.audits.list(app.user()), rows -> table.getItems().setAll(rows));
    }

    private void show(AuditRow audit) {
        app.<AuditController>show("audit", c -> c.setAudit(audit.id()));
    }

    @FXML
    private void openAudit() {
        show(table.getSelectionModel().getSelectedItem());
    }
}

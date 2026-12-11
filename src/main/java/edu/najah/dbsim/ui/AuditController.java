package edu.najah.dbsim.ui;

import edu.najah.dbsim.model.FindingStatus;
import edu.najah.dbsim.service.AuditRow;
import edu.najah.dbsim.service.FindingRow;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.util.StringConverter;

/** One audit and its findings. */
public class AuditController extends Controller {

    private record Loaded(AuditRow audit, List<FindingRow> findings) {
    }

    @FXML private Label title;
    @FXML private Label score;
    @FXML private Label counts;
    @FXML private TableView<FindingRow> table;
    @FXML private TextArea explanation;
    @FXML private TextArea fix;
    @FXML private HBox statusForm;
    @FXML private ComboBox<FindingStatus> status;
    @FXML private Button statusButton;

    private int auditId;

    void setAudit(int id) {
        auditId = id;
    }

    @Override
    protected void open() {
        Tables.column(table, "Category", 120, f -> Format.name(f.category()));
        Tables.column(table, "Severity", 80, f -> Format.name(f.severity()));
        Tables.column(table, "Rule", 60, FindingRow::rule);
        Tables.column(table, "Problem", 240, FindingRow::title);
        Tables.column(table, "Where", 220, FindingRow::object);
        Tables.column(table, "Status", 110, f -> Format.name(f.status()));
        Tables.empty(table, "This audit has no findings.");
        Tables.enableForSelection(table, statusButton);
        status.getItems().setAll(FindingStatus.values());
        status.setConverter(new StringConverter<>() {
            @Override
            public String toString(FindingStatus value) {
                return value == null ? "" : Format.name(value);
            }

            @Override
            public FindingStatus fromString(String text) {
                return null;
            }
        });
        table.getSelectionModel().selectedItemProperty().addListener((o, old, finding) -> {
            explanation.setText(finding == null ? "" : finding.explanation());
            fix.setText(finding == null ? "" : Format.text(finding.fixSql()));
            status.setValue(finding == null ? FindingStatus.OPEN : finding.status());
        });
        refresh(null);
    }

    private void refresh(Integer findingToSelect) {
        background(() -> new Loaded(app.audits.get(app.user(), auditId), app.audits.findings(app.user(), auditId)),
                loaded -> fill(loaded, findingToSelect));
    }

    private void fill(Loaded loaded, Integer findingToSelect) {
        AuditRow audit = loaded.audit();
        title.setText("Audit " + audit.id() + " of " + audit.owner());
        score.setText(audit.score() == null ? Format.name(audit.status()) : audit.score() + " / 100");
        counts.setText(audit.findings() + " findings: " + audit.critical() + " critical, " + audit.errors()
                + " errors, " + audit.warnings() + " warnings, " + audit.infos() + " infos. " + audit.open()
                + " are still open.");
        boolean mine = audit.ownerId() == app.user().getUserId();
        statusForm.setVisible(mine);
        statusForm.setManaged(mine);
        table.getItems().setAll(loaded.findings());
        for (FindingRow finding : loaded.findings()) {
            if (findingToSelect == null || finding.id() == findingToSelect) {
                table.getSelectionModel().select(finding);
                return;
            }
        }
    }

    /** A trigger in the database changes the score, so everything is read again. */
    @FXML
    private void changeStatus() {
        int findingId = table.getSelectionModel().getSelectedItem().id();
        FindingStatus newStatus = status.getValue();
        background(() -> {
            app.audits.setStatus(app.user(), findingId, newStatus);
            return null;
        }, done -> refresh(findingId));
    }

    @FXML
    private void pdf() {
        background(() -> app.reports.auditPdf(app.user(), auditId), app::openFile);
    }

    @FXML
    private void back() {
        app.show("audits");
    }
}

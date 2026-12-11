package edu.najah.dbsim.service;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.AuditStatus;
import edu.najah.dbsim.model.Finding;
import edu.najah.dbsim.model.FindingStatus;
import edu.najah.dbsim.model.RuleCategory;
import edu.najah.dbsim.model.Severity;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/** Audits: reads the views with JDBC, and changes the status of a finding with JPA. */
public class AuditService {

    private final Jpa jpa;
    private final Database database;

    public AuditService(Jpa jpa, Database database) {
        this.jpa = jpa;
        this.database = database;
    }

    /** The user's own audits, or all of them for an admin. The newest first. */
    public List<AuditRow> list(AppUser user) {
        String sql = """
                SELECT v.*, u.full_name FROM v_audit_report v JOIN app_user u ON u.user_id = v.owner_id
                WHERE ? OR v.owner_id = ? ORDER BY v.created_at DESC""";
        try (Connection connection = database.connect();
             PreparedStatement query = connection.prepareStatement(sql)) {
            query.setBoolean(1, Access.isAdmin(user));
            query.setInt(2, user.getUserId());
            List<AuditRow> list = new ArrayList<>();
            try (ResultSet row = query.executeQuery()) {
                while (row.next()) {
                    list.add(new AuditRow(row.getInt("audit_id"), row.getInt("owner_id"), row.getString("full_name"),
                            row.getInt("input_level"), AuditStatus.valueOf(row.getString("status")),
                            row.getBigDecimal("health_score"), row.getObject("created_at", OffsetDateTime.class),
                            row.getInt("finding_count"), row.getInt("critical_count"), row.getInt("error_count"),
                            row.getInt("warning_count"), row.getInt("info_count"), row.getInt("open_count")));
                }
            }
            return list;
        } catch (SQLException e) {
            throw Errors.wrap(e);
        }
    }

    /** One audit, read again. */
    public AuditRow get(AppUser user, int auditId) {
        return list(user).stream().filter(a -> a.id() == auditId).findFirst()
                .orElseThrow(() -> new UserException("This audit does not exist, or you may not open it."));
    }

    public List<FindingRow> findings(AppUser user, int auditId) {
        get(user, auditId);
        String sql = "SELECT * FROM v_finding_detail WHERE audit_id = ? ORDER BY category, severity DESC, finding_id";
        try (Connection connection = database.connect();
             PreparedStatement query = connection.prepareStatement(sql)) {
            query.setInt(1, auditId);
            List<FindingRow> list = new ArrayList<>();
            try (ResultSet row = query.executeQuery()) {
                while (row.next()) {
                    list.add(new FindingRow(row.getInt("finding_id"), row.getString("rule_code"),
                            RuleCategory.valueOf(row.getString("category")), row.getString("rule_title"),
                            row.getString("object_ref"), Severity.valueOf(row.getString("severity")),
                            FindingStatus.valueOf(row.getString("status")), row.getString("explanation"),
                            row.getString("fix_sql")));
                }
            }
            return list;
        } catch (SQLException e) {
            throw Errors.wrap(e);
        }
    }

    /** Only the owner of the audit can do this. A trigger then updates the score, so read it again. */
    public void setStatus(AppUser user, int findingId, FindingStatus status) {
        jpa.inTransaction(em -> {
            Finding finding = em.find(Finding.class, findingId);
            if (finding == null || !finding.getAudit().getOwner().getUserId().equals(user.getUserId())) {
                throw new UserException("Only the owner of the audit can change a finding.");
            }
            finding.setStatus(status);
            return null;
        });
    }
}

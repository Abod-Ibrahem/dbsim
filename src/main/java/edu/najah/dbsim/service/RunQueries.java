package edu.najah.dbsim.service;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.ExecutionStatus;
import edu.najah.dbsim.model.IsolationLevel;
import edu.najah.dbsim.model.TxnStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/** Reads saved runs with JDBC. Users see the runs they started and the runs of their own simulations. */
public class RunQueries {

    private static final String VISIBLE = """
            SELECT v.*, u.full_name AS started_by_name
            FROM v_execution_summary v
            JOIN simulation s ON s.simulation_id = v.simulation_id
            JOIN app_user u ON u.user_id = v.started_by
            WHERE (? OR v.started_by = ? OR s.owner_id = ?)""";

    private interface RowReader<T> {
        T read(ResultSet row) throws SQLException;
    }

    private final Database database;

    public RunQueries(Database database) {
        this.database = database;
    }

    /** The newest runs first. */
    public List<RunRow> list(AppUser user) {
        return query(VISIBLE + " ORDER BY v.execution_id DESC", RunQueries::runRow,
                Access.isAdmin(user), user.getUserId(), user.getUserId());
    }

    public RunDetails details(AppUser user, int runId) {
        List<RunRow> found = query(VISIBLE + " AND v.execution_id = ?", RunQueries::runRow,
                Access.isAdmin(user), user.getUserId(), user.getUserId(), runId);
        if (found.isEmpty()) {
            throw new UserException("This run does not exist, or you may not open it.");
        }
        return new RunDetails(found.getFirst(), transactions(runId), events(runId), deadlocks(runId),
                anomalies(runId));
    }

    private List<RunDetails.Txn> transactions(int runId) {
        return query("""
                SELECT t.label, r.status, r.start_ts, r.commit_ts, r.abort_reason
                FROM transaction_run r JOIN sim_transaction t USING (transaction_id)
                WHERE r.execution_id = ? ORDER BY length(t.label), t.label""",
                row -> new RunDetails.Txn(row.getString("label"), TxnStatus.valueOf(row.getString("status")),
                        row.getInt("start_ts"), row.getObject("commit_ts", Integer.class),
                        row.getString("abort_reason")), runId);
    }

    private List<RunDetails.Event> events(int runId) {
        return query("""
                SELECT e.step_no, e.seq_in_step, t.label, e.event_type, e.message
                FROM execution_event e LEFT JOIN sim_transaction t USING (transaction_id)
                WHERE e.execution_id = ? ORDER BY e.step_no, e.seq_in_step""",
                row -> new RunDetails.Event(row.getInt("step_no"), row.getInt("seq_in_step"), row.getString("label"),
                        EventType.valueOf(row.getString("event_type")), row.getString("message")), runId);
    }

    private List<RunDetails.Deadlock> deadlocks(int runId) {
        return query("""
                SELECT d.detected_step, v.label AS victim,
                       string_agg(t.label, ' -> ' ORDER BY m.cycle_position) AS cycle
                FROM deadlock d
                JOIN deadlock_member m USING (deadlock_id)
                JOIN sim_transaction t ON t.transaction_id = m.transaction_id
                LEFT JOIN sim_transaction v ON v.transaction_id = d.victim_txn_id
                WHERE d.execution_id = ?
                GROUP BY d.deadlock_id, v.label ORDER BY d.detected_step, d.deadlock_id""",
                row -> new RunDetails.Deadlock(row.getInt("detected_step"), row.getString("cycle"),
                        row.getString("victim")), runId);
    }

    private List<RunDetails.AnomalyRow> anomalies(int runId) {
        return query("""
                SELECT a.phenomenon, a.description, string_agg(
                           t.label || ' (' || lower(replace(m.member_role, '_', ' and ')) || ')', ', '
                           ORDER BY length(t.label), t.label) AS members
                FROM anomaly a
                JOIN anomaly_member m USING (anomaly_id)
                JOIN sim_transaction t ON t.transaction_id = m.transaction_id
                WHERE m.execution_id = ?
                GROUP BY a.anomaly_id ORDER BY a.anomaly_id""",
                row -> new RunDetails.AnomalyRow(row.getString("phenomenon"), row.getString("description"),
                        row.getString("members")), runId);
    }

    private static RunRow runRow(ResultSet row) throws SQLException {
        return new RunRow(row.getInt("execution_id"), row.getInt("simulation_id"), row.getString("simulation_name"),
                row.getString("started_by_name"), ConcurrencyMode.valueOf(row.getString("concurrency_mode")),
                IsolationLevel.valueOf(row.getString("isolation_level")),
                DeadlockPolicy.valueOf(row.getString("deadlock_policy")),
                ExecutionStatus.valueOf(row.getString("status")), row.getInt("current_step"),
                row.getObject("is_serializable", Boolean.class), row.getObject("started_at", OffsetDateTime.class),
                row.getInt("txn_count"), row.getInt("commit_count"), row.getInt("abort_count"),
                row.getInt("wait_count"), row.getInt("deadlock_count"), row.getInt("anomaly_count"),
                row.getBigDecimal("throughput"));
    }

    private <T> List<T> query(String sql, RowReader<T> reader, Object... values) {
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                statement.setObject(i + 1, values[i]);
            }
            List<T> list = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    list.add(reader.read(rows));
                }
            }
            return list;
        } catch (SQLException e) {
            throw Errors.wrap(e);
        }
    }
}

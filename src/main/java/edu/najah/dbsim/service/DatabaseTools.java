package edu.najah.dbsim.service;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.model.AppUser;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** The views, functions and triggers of the database, for the Database screen. Users reach only their own rows. */
public class DatabaseTools {

    private static final String OWN_RUN =
            "started_by = ? OR simulation_id IN (SELECT simulation_id FROM simulation WHERE owner_id = ?)";

    public enum View {
        EXECUTION_SUMMARY("v_execution_summary", "execution_id", OWN_RUN),
        AUDIT_REPORT("v_audit_report", "audit_id", "owner_id = ? OR owner_id = ?"),
        FINDING_DETAIL("v_finding_detail", "finding_id", "owner_id = ? OR owner_id = ?");

        private final String view;
        private final String key;
        private final String ownRows;

        View(String view, String key, String ownRows) {
            this.view = view;
            this.key = key;
            this.ownRows = ownRows;
        }

        private String sql() {
            return "SELECT * FROM " + view + " WHERE (? OR " + ownRows + ") ORDER BY " + key;
        }

        @Override
        public String toString() {
            return view;
        }
    }

    public enum Function {
        HEALTH_SCORE("fn_audit_health_score", View.AUDIT_REPORT),
        THROUGHPUT("fn_execution_throughput", View.EXECUTION_SUMMARY);

        private final String function;
        private final View source;

        Function(String function, View source) {
            this.function = function;
            this.source = source;
        }

        /** The view that lists the numbers this function can be called with. */
        public View source() {
            return source;
        }

        public String sql() {
            return "SELECT " + function + "(?)";
        }

        @Override
        public String toString() {
            return function;
        }
    }

    private final Database database;

    public DatabaseTools(Database database) {
        this.database = database;
    }

    public TableData show(AppUser user, View view) {
        try (Connection connection = database.connect();
             PreparedStatement query = connection.prepareStatement(view.sql())) {
            query.setBoolean(1, Access.isAdmin(user));
            query.setInt(2, user.getUserId());
            query.setInt(3, user.getUserId());
            try (ResultSet result = query.executeQuery()) {
                int count = result.getMetaData().getColumnCount();
                List<String> columns = new ArrayList<>();
                for (int i = 1; i <= count; i++) {
                    columns.add(result.getMetaData().getColumnLabel(i));
                }
                List<List<String>> rows = new ArrayList<>();
                while (result.next()) {
                    List<String> row = new ArrayList<>();
                    for (int i = 1; i <= count; i++) {
                        String value = result.getString(i);
                        row.add(value == null ? "" : value);
                    }
                    rows.add(row);
                }
                return new TableData(columns, rows);
            }
        } catch (SQLException e) {
            throw Errors.wrap(e);
        }
    }

    /** The numbers (first column) of the rows that the user may see. */
    public List<Integer> ids(AppUser user, View view) {
        return show(user, view).rows().stream().map(row -> Integer.valueOf(row.getFirst())).toList();
    }

    public String call(AppUser user, Function function, int id) {
        checkVisible(user, function.source(), id);
        try (Connection connection = database.connect();
             PreparedStatement call = connection.prepareStatement(function.sql())) {
            call.setInt(1, id);
            try (ResultSet result = call.executeQuery()) {
                result.next();
                return result.getString(1);
            }
        } catch (SQLException e) {
            throw Errors.wrap(e);
        }
    }

    /** Tries to change a saved event. A trigger rejects it; this returns the message of the trigger. */
    public String tryToChangeAnEvent(AppUser user, int runId) {
        checkVisible(user, View.EXECUTION_SUMMARY, runId);
        String sql = "UPDATE execution_event SET message = 'changed' WHERE execution_id = ?";
        try (Connection connection = database.connect()) {
            connection.setAutoCommit(false);
            try (PreparedStatement update = connection.prepareStatement(sql)) {
                update.setInt(1, runId);
                int changed = update.executeUpdate();
                return changed == 0 ? "This run has no events. Choose another run."
                        : "The trigger did not reject the change. Run database file 03 again.";
            } catch (SQLException e) {
                return Errors.message(e);
            } finally {
                connection.rollback();
            }
        } catch (SQLException e) {
            throw Errors.wrap(e);
        }
    }

    private void checkVisible(AppUser user, View view, int id) {
        if (!ids(user, view).contains(id)) {
            throw new UserException("There is no row " + id + " that you may use.");
        }
    }
}

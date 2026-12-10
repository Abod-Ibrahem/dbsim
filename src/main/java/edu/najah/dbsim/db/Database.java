package edu.najah.dbsim.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Opens JDBC connections. The caller closes each connection, best with try-with-resources. */
public class Database {

    private final DbConfig config;

    public Database(DbConfig config) {
        this.config = config;
    }

    public Connection connect() {
        try {
            return DriverManager.getConnection(config.url(), config.user(), config.password());
        } catch (SQLException e) {
            throw new DatabaseException(explain(e), e);
        }
    }

    /** Connects and reads one row, so that a wrong setup is noticed when the app starts. */
    public void check() {
        try (Connection connection = connect();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT user_id FROM app_user LIMIT 1")) {
            rows.next();
        } catch (SQLException e) {
            throw new DatabaseException(explain(e), e);
        }
    }

    /** Turns an SQLSTATE code into a message for the user. */
    private String explain(SQLException e) {
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        return switch (state) {
            case "08001", "08004", "08006" -> "PostgreSQL is not running, or it cannot be reached at\n"
                    + config.url() + "\nStart PostgreSQL and open the app again.";
            case "28000", "28P01" -> "PostgreSQL did not accept the user " + config.user() + ".\n"
                    + "Check db.user and db.password in db.properties.";
            case "3D000" -> "The database in db.properties does not exist.\nSee the README, step 2.";
            case "3F000", "42P01", "42501" -> "The user " + config.user() + " cannot use the tables.\n"
                    + "Run the database files again, and file 05 last. See the README, step 2.";
            default -> "The database reported a problem:\n" + e.getMessage();
        };
    }
}

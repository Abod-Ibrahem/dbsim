package edu.najah.dbsim.db;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;

class DatabaseTest {

    @Test
    void serverNotRunningGivesAClearMessage() {
        Database database = new Database(
                new DbConfig("jdbc:postgresql://localhost:1/dbsim_design", "dbsim_app", "x"));
        DatabaseException e = assertThrows(DatabaseException.class, database::connect);
        assertTrue(e.getMessage().contains("PostgreSQL is not running"), e.getMessage());
    }

    @Test
    void wrongPasswordGivesAClearMessage() {
        DbConfig real = TestDatabase.config();
        Database database = new Database(new DbConfig(real.url(), real.user(), real.password() + "wrong"));
        DatabaseException e = assertThrows(DatabaseException.class, database::connect);
        assertTrue(e.getMessage().contains("db.properties"), e.getMessage());
    }

    @Test
    void jdbcConnectsAsDbsimAppAndReadsOneRow() throws Exception {
        try (Connection connection = TestDatabase.open().connect();
             Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery(
                     "SELECT current_user, full_name FROM app_user WHERE user_id = 1")) {
            assertTrue(row.next());
            assertEquals("dbsim_app", row.getString(1));
            assertEquals("System Administrator", row.getString(2));
        }
    }

    @Test
    void entityManagerReadsOneRow() {
        try (Jpa jpa = new Jpa(TestDatabase.config()); EntityManager em = jpa.createEntityManager()) {
            assertEquals("dbsim_app", em.createNativeQuery("SELECT current_user", String.class).getSingleResult());
            assertEquals("System Administrator", em.createNativeQuery(
                    "SELECT full_name FROM app_user WHERE user_id = 1", String.class).getSingleResult());
        }
    }

    @Test
    void appUserCanUseEveryTableViewAndFunction() throws Exception {
        try (Connection connection = TestDatabase.open().connect();
             Statement statement = connection.createStatement()) {
            try (ResultSet row = statement.executeQuery("""
                    SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                    WHERE n.nspname = 'dbsim' AND c.relkind = 'r'
                      AND NOT (has_table_privilege(c.oid, 'SELECT') AND has_table_privilege(c.oid, 'INSERT')
                           AND has_table_privilege(c.oid, 'UPDATE') AND has_table_privilege(c.oid, 'DELETE'))""")) {
                row.next();
                assertEquals(0, row.getInt(1));
            }
            for (String query : new String[] {"SELECT * FROM v_execution_summary", "SELECT * FROM v_audit_report",
                    "SELECT * FROM v_finding_detail", "SELECT fn_audit_health_score(1)",
                    "SELECT fn_execution_throughput(1)"}) {
                try (ResultSet rows = statement.executeQuery(query)) {
                    assertTrue(rows.next(), query);
                }
            }
        }
    }

    @Test
    void appUserIsNotTheOwnerOfTheTables() throws Exception {
        try (Connection connection = TestDatabase.open().connect();
             Statement statement = connection.createStatement()) {
            SQLException e = assertThrows(SQLException.class, () -> statement.execute("DROP TABLE finding"));
            assertEquals("42501", e.getSQLState());
        }
    }
}

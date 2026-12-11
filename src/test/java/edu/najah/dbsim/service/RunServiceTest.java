package edu.najah.dbsim.service;

import static edu.najah.dbsim.model.ConcurrencyMode.*;
import static edu.najah.dbsim.model.DeadlockPolicy.*;
import static edu.najah.dbsim.model.IsolationLevel.*;
import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.engine.RunSettings;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.ExecutionStatus;
import edu.najah.dbsim.model.IsolationLevel;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RunServiceTest extends ServiceTest {

    private static final int CLASSIC_DEADLOCK = 6;
    private static final RunSettings STRICT = new RunSettings(STRICT_2PL, SERIALIZABLE, DETECT_YOUNGEST);

    private RunSession finish(RunSession session) {
        while (!session.isFinished()) {
            session.step();
        }
        return session;
    }

    private List<String> rows(String sql, int runId) throws Exception {
        List<String> rows = new ArrayList<>();
        try (Connection connection = database.connect(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setInt(1, runId);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    StringBuilder row = new StringBuilder();
                    for (int i = 1; i <= result.getMetaData().getColumnCount(); i++) {
                        row.append(result.getString(i)).append(' ');
                    }
                    rows.add(row.toString());
                }
            }
        }
        return rows;
    }

    /**
     * The messages may be worded differently, so they are not compared.
     * Sample runs 3, 4 and 11 keep only the results, without their events and waits.
     */
    @ParameterizedTest
    @CsvSource({"1, 1, STRICT_2PL, SERIALIZABLE, true", "6, 6, STRICT_2PL, SERIALIZABLE, true",
            "3, 1, MVCC_SI, SNAPSHOT, false", "11, 6, MVCC_SI, SNAPSHOT, false",
            "2, 1, MVCC_SI, READ_COMMITTED, true", "8, 3, MVCC_SI, READ_COMMITTED, true",
            "4, 2, STRICT_2PL, READ_UNCOMMITTED, false"})
    void savesTheSameStepsAsTheSampleRun(int sampleRun, int simulation, ConcurrencyMode mode, IsolationLevel level,
                                         boolean withEvents) throws Exception {
        RunSettings settings = new RunSettings(mode, level, DETECT_YOUNGEST);
        int run = finish(runs.start(newStudent(), simulation, settings)).runId();

        for (String sql : List.of(
                """
                SELECT step_no, seq_in_step, e.transaction_id, e.event_type, o.operation_id, o.outcome,
                       o.value_read, v.version_no, l.item_id, l.lock_mode, l.lock_action, l.queue_position
                FROM execution_event e
                LEFT JOIN operation_event o USING (execution_id, step_no, seq_in_step)
                LEFT JOIN lock_event l USING (execution_id, step_no, seq_in_step)
                LEFT JOIN data_version v ON v.version_id = o.version_id
                WHERE e.execution_id = ? ORDER BY 1, 2""",
                """
                SELECT transaction_id, status, start_ts, commit_ts, abort_reason, next_op_seq
                FROM transaction_run WHERE execution_id = ? ORDER BY 1""",
                """
                SELECT item_id, transaction_id, version_no, value, created_step, commit_ts
                FROM data_version WHERE execution_id = ? ORDER BY 1, 3""",
                """
                SELECT source_txn_id, target_txn_id, item_id, edge_type, detected_step, resolved_step
                FROM dependency_edge WHERE execution_id = ? ORDER BY 1, 2, 4, 5""",
                """
                SELECT d.victim_txn_id, d.detected_step, d.resolved_step, m.transaction_id, m.cycle_position
                FROM deadlock d JOIN deadlock_member m USING (deadlock_id)
                WHERE d.execution_id = ? ORDER BY m.cycle_position""",
                """
                SELECT a.phenomenon, a.detected_step, m.transaction_id, m.member_role
                FROM anomaly a JOIN anomaly_member m USING (anomaly_id)
                WHERE m.execution_id = ? ORDER BY 3""",
                "SELECT status, current_step, is_serializable, deadlock_policy, concurrency_mode, isolation_level FROM execution WHERE execution_id = ?")) {
            if (withEvents || !(sql.contains("execution_event") || sql.contains("dependency_edge"))) {
                assertEquals(rows(sql, sampleRun), rows(sql, run), sql);
            }
        }
    }

    @Test
    void failedStepLeavesNothingBehindAndCanBeTriedAgain() throws Exception {
        RunSession session = runs.start(newStudent(), CLASSIC_DEADLOCK, STRICT);
        session.step();
        // Another window has already saved step 2.
        try (Connection connection = database.connect(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE execution SET current_step = 2 WHERE execution_id = " + session.runId());
        }
        assertThrows(UserException.class, session::step);
        assertEquals(2, rows("SELECT * FROM execution_event WHERE execution_id = ?", session.runId()).size());
        assertEquals(1, session.state().step());

        try (Connection connection = database.connect(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE execution SET current_step = 1 WHERE execution_id = " + session.runId());
        }
        assertEquals(2, session.step().state().step());
    }

    @Test
    void stepThatFailsHalfwayIsRolledBack() throws Exception {
        RunSession session = runs.start(newStudent(), CLASSIC_DEADLOCK, STRICT);
        // The second event of step 1 cannot be saved, after the first one was.
        try (Connection connection = database.connect(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO execution_event VALUES (" + session.runId()
                    + ", 1, 2, NULL, 'STATUS_CHANGE', 'in the way')");
        }
        assertThrows(UserException.class, session::step);
        assertEquals(1, rows("SELECT * FROM execution_event WHERE execution_id = ?", session.runId()).size());
        assertEquals(List.of("0 "), rows("SELECT current_step FROM execution WHERE execution_id = ?", session.runId()));
    }

    @Test
    void unfinishedRunCanBeContinued() {
        AppUser user = newStudent();
        RunSession session = runs.start(user, CLASSIC_DEADLOCK, STRICT);
        session.step();
        session.step();
        RunSession again = runs.resume(user, session.runId());
        assertEquals(2, again.state().step());
        finish(again);
        assertEquals(6, again.state().step());
        assertEquals(Map.of("A", "1", "B", "1"), again.state().values());
    }

    @Test
    void onlyThePersonWhoStartedARunCanContinueIt() {
        RunSession session = runs.start(newStudent(), CLASSIC_DEADLOCK, STRICT);
        AppUser other = newStudent();
        assertThrows(UserException.class, () -> runs.resume(other, session.runId()));
    }

    @Test
    void finishedRunCannotBeContinued() {
        AppUser user = newStudent();
        int run = finish(runs.start(user, CLASSIC_DEADLOCK, STRICT)).runId();
        UserException e = assertThrows(UserException.class, () -> runs.resume(user, run));
        assertEquals("This run is already finished.", e.getMessage());
    }

    /** A run that was saved but never started, such as sample run 12. */
    @Test
    void savedRunThatNeverStartedCanBeRun() throws Exception {
        AppUser user = newStudent();
        int run;
        try (Connection connection = database.connect(); Statement statement = connection.createStatement();
             ResultSet key = statement.executeQuery("""
                     INSERT INTO execution (simulation_id, started_by, concurrency_mode, isolation_level,
                                            engine_version)
                     VALUES (6, %d, 'STRICT_2PL', 'SERIALIZABLE', '1.0.0')
                     RETURNING execution_id""".formatted(user.getUserId()))) {
            key.next();
            run = key.getInt(1);
        }
        finish(runs.resume(user, run));
        assertEquals(List.of("COMPLETED 6 "),
                rows("SELECT status, current_step FROM execution WHERE execution_id = ?", run));
    }

    @Test
    void simulationOfSomeoneElseCannotBeRun() {
        assertThrows(UserException.class, () -> runs.start(newStudent(), 7, STRICT));
    }

    @Test
    void runWithRestartsCannotBeContinued() {
        assertThrows(UserException.class, () -> runs.resume(sampleUser("lina.odeh@stu.dbsim.ps"), 9));
    }

    @Test
    void templateThatUsesScanCannotBeRun() {
        UserException e = assertThrows(UserException.class, () -> runs.start(newStudent(), 4, STRICT));
        assertTrue(e.getMessage().contains("SCAN"), e.getMessage());
    }

    @Test
    void everyModeRunsToTheEndAndIsSaved() {
        AppUser user = newStudent();
        for (RunSettings settings : RunSettings.all()) {
            for (int simulation : new int[] {1, 2, 3, 6}) {
                finish(runs.start(user, simulation, settings));
            }
        }
        List<RunRow> saved = runQueries.list(user);
        assertEquals(4 * RunSettings.all().size(), saved.size());
        assertTrue(saved.stream().allMatch(r -> r.status() == ExecutionStatus.COMPLETED));
    }

    @Test
    void recoverabilityOfASavedRunIsCalculated() {
        AppUser admin = sampleUser("admin@dbsim.ps");
        assertEquals("strict", runs.recoverability(admin, 6));
        assertEquals("non-recoverable", runs.recoverability(admin, 4));
        // Run 7 uses SCAN, and run 9 restarts aborted transactions and is not finished.
        assertEquals("not available", runs.recoverability(admin, 7));
        assertEquals("not available", runs.recoverability(admin, 9));
    }

    @Test
    void everyStrictSerializableRunIsStrict() {
        AppUser user = newStudent();
        for (RunSettings settings : RunSettings.all()) {
            if (settings.mode() == ConcurrencyMode.STRICT_2PL && settings.isolation() == IsolationLevel.SERIALIZABLE) {
                for (int simulation : new int[] {1, 2, 3, 6}) {
                    int run = finish(runs.start(user, simulation, settings)).runId();
                    assertEquals("strict", runs.recoverability(user, run), settings + " " + simulation);
                }
            }
        }
    }

    @Test
    void recoverabilityOfARunOfSomeoneElseCannotBeRead() {
        assertThrows(UserException.class, () -> runs.recoverability(newStudent(), 6));
    }
}

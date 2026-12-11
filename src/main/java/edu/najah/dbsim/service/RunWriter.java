package edu.najah.dbsim.service;

import edu.najah.dbsim.engine.Analysis;
import edu.najah.dbsim.engine.Anomaly;
import edu.najah.dbsim.engine.Engine;
import edu.najah.dbsim.engine.EngineEvent;
import edu.najah.dbsim.engine.EngineState;
import edu.najah.dbsim.engine.OpRef;
import edu.najah.dbsim.engine.RunSettings;
import edu.najah.dbsim.engine.StepResult;
import edu.najah.dbsim.model.EdgeType;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** Saves runs with JDBC. It never commits: the caller commits or rolls back. */
final class RunWriter {

    private static final int MAX_MESSAGE = 500;

    private final Connection connection;
    private final int runId;
    private final SimulationMapper.Ids ids;

    RunWriter(Connection connection, int runId, SimulationMapper.Ids ids) {
        this.connection = connection;
        this.runId = runId;
        this.ids = ids;
    }

    /** Saves a new run with its transactions and returns its id. */
    static int createRun(Connection connection, int simulationId, int userId, RunSettings settings,
                         SimulationMapper.Ids ids) throws SQLException {
        int runId;
        try (PreparedStatement insert = prepare(connection, """
                INSERT INTO execution (simulation_id, started_by, concurrency_mode, isolation_level,
                                       deadlock_policy, engine_version, status, started_at)
                VALUES (?, ?, ?::concurrency_mode, ?::isolation_level, ?::deadlock_policy, ?, 'RUNNING', now())
                RETURNING execution_id""", simulationId, userId, settings.mode(), settings.isolation(),
                settings.deadlockPolicy(), Engine.VERSION);
             ResultSet key = insert.executeQuery()) {
            key.next();
            runId = key.getInt(1);
        }
        new RunWriter(connection, runId, ids).insertTransactions();
        return runId;
    }

    /** A run that was saved but never started. */
    void startCreatedRun() throws SQLException {
        update("UPDATE execution SET status = 'RUNNING', started_at = now() WHERE execution_id = ?", runId);
        insertTransactions();
    }

    private void insertTransactions() throws SQLException {
        for (int transactionId : ids.transactions().values()) {
            update("INSERT INTO transaction_run (execution_id, transaction_id, start_ts) VALUES (?, ?, 0)",
                    runId, transactionId);
        }
    }

    /** Saves one step: the run, its transactions, versions, events, locks, edges and deadlocks, and the result at the end. */
    void saveStep(StepResult result, Analysis analysis) throws SQLException {
        EngineState state = result.state();
        saveRun(state, analysis);
        saveTransactions(state);
        saveVersions(state);
        saveEvents(state.step(), result.events());
        saveWaitEdges(state);
        saveDeadlocks(state);
        if (state.finished()) {
            saveConflicts(analysis);
            saveAnomalies(state.step(), analysis);
        }
    }

    private void saveRun(EngineState state, Analysis analysis) throws SQLException {
        int changed = update("""
                UPDATE execution
                SET current_step = ?, status = ?::execution_status,
                    finished_at = CASE WHEN ? THEN now() END, is_serializable = ?
                WHERE execution_id = ? AND current_step = ?""",
                state.step(), state.finished() ? "COMPLETED" : "RUNNING", state.finished(),
                state.finished() ? (Boolean) analysis.serializable() : null, runId, state.step() - 1);
        if (changed == 0) {
            throw new UserException("This run was changed or deleted in another window. Open it again.");
        }
    }

    private void saveTransactions(EngineState state) throws SQLException {
        for (EngineState.Txn txn : state.transactions()) {
            update("""
                    UPDATE transaction_run
                    SET status = ?::txn_status, start_ts = ?, commit_ts = ?, abort_reason = ?, next_op_seq = ?
                    WHERE execution_id = ? AND transaction_id = ?""",
                    txn.status(), txn.startTs() == null ? 0 : txn.startTs(), txn.commitTs(), txn.abortReason(),
                    txn.nextSeq(), runId, transaction(txn.label()));
        }
    }

    /** Version 0 is the starting value. It is in data_item, so it is not saved here. */
    private void saveVersions(EngineState state) throws SQLException {
        for (EngineState.Version version : state.versions()) {
            if (version.number() == 0) {
                continue;
            }
            int item = ids.items().get(version.item());
            if (version.createdStep() == state.step()) {
                update("""
                        INSERT INTO data_version (item_id, execution_id, transaction_id, version_no, value, created_step)
                        VALUES (?, ?, ?, ?, ?::jsonb, ?)""",
                        item, runId, transaction(version.writer()), version.number(), version.value(), state.step());
            } else if (version.commitTs() != null && version.commitTs() == state.step()) {
                update("UPDATE data_version SET commit_ts = ? WHERE item_id = ? AND execution_id = ? AND version_no = ?",
                        state.step(), item, runId, version.number());
            }
        }
    }

    private void saveEvents(int step, List<EngineEvent> events) throws SQLException {
        for (int i = 0; i < events.size(); i++) {
            EngineEvent event = events.get(i);
            int seq = i + 1;
            String message = event.message();
            update("INSERT INTO execution_event VALUES (?, ?, ?, ?, ?::event_type, ?, ?::jsonb)",
                    runId, step, seq, transaction(event.txn()), event.type(),
                    message.length() <= MAX_MESSAGE ? message : message.substring(0, MAX_MESSAGE - 1) + "…",
                    event.details());
            if (event.operation() != null) {
                saveOperationEvent(step, seq, event.txn(), event.operation());
            }
            if (event.lock() != null) {
                EngineEvent.LockInfo lock = event.lock();
                update("INSERT INTO lock_event VALUES (?, ?, ?, ?, ?::lock_mode, ?::lock_action, ?)",
                        runId, step, seq, ids.items().get(lock.item()), lock.mode(), lock.action(),
                        lock.queuePosition());
            }
        }
    }

    private void saveOperationEvent(int step, int seq, String txn, EngineEvent.OperationInfo op) throws SQLException {
        update("""
                INSERT INTO operation_event (execution_id, step_no, seq_in_step, operation_id, outcome, value_read,
                                             version_id)
                VALUES (?, ?, ?, ?, ?::op_outcome, ?::jsonb,
                        (SELECT version_id FROM data_version
                         WHERE execution_id = ? AND item_id = ? AND version_no = ?))""",
                runId, step, seq, ids.operations().get(new OpRef(txn, op.seq())), op.outcome(), op.valueRead(),
                runId, ids.items().get(op.item()), op.versionRead());
    }

    private void saveWaitEdges(EngineState state) throws SQLException {
        for (EngineState.WaitEdge edge : state.waitEdges()) {
            int waiter = transaction(edge.waiter());
            int holder = transaction(edge.holder());
            int item = ids.items().get(edge.item());
            if (edge.detectedStep() == state.step()) {
                insertEdge(waiter, holder, item, EdgeType.WAIT_FOR, edge.detectedStep(), edge.resolvedStep());
            } else if (edge.resolvedStep() != null && edge.resolvedStep() == state.step()) {
                update("""
                        UPDATE dependency_edge SET resolved_step = ?
                        WHERE execution_id = ? AND source_txn_id = ? AND target_txn_id = ? AND item_id = ?
                          AND edge_type = 'WAIT_FOR' AND resolved_step IS NULL""",
                        state.step(), runId, waiter, holder, item);
            }
        }
    }

    private void saveConflicts(Analysis analysis) throws SQLException {
        for (Analysis.Edge edge : analysis.conflicts()) {
            insertEdge(transaction(edge.from()), transaction(edge.to()), ids.items().get(edge.item()), edge.type(),
                    edge.step(), null);
        }
    }

    private void insertEdge(int source, int target, int item, EdgeType type, int detected, Integer resolved)
            throws SQLException {
        update("""
                INSERT INTO dependency_edge (execution_id, source_txn_id, target_txn_id, item_id, edge_type,
                                             detected_step, resolved_step)
                VALUES (?, ?, ?, ?, ?::edge_type, ?, ?)""", runId, source, target, item, type, detected, resolved);
    }

    /** The deadlock and its members must be in one transaction, because a trigger checks them at commit. */
    private void saveDeadlocks(EngineState state) throws SQLException {
        for (EngineState.Deadlock deadlock : state.deadlocks()) {
            if (deadlock.step() != state.step()) {
                continue;
            }
            int id = insertAndGetId("""
                    INSERT INTO deadlock (execution_id, victim_txn_id, detected_step, resolved_step)
                    VALUES (?, ?, ?, ?) RETURNING deadlock_id""",
                    runId, transaction(deadlock.victim()), deadlock.step(), deadlock.step());
            int position = 1;
            for (String label : deadlock.cycle()) {
                update("INSERT INTO deadlock_member VALUES (?, ?, ?, ?)", id, runId, transaction(label), position++);
            }
        }
    }

    private void saveAnomalies(int step, Analysis analysis) throws SQLException {
        for (Anomaly anomaly : analysis.anomalies()) {
            int id = insertAndGetId("""
                    INSERT INTO anomaly (phenomenon, description, detected_step)
                    VALUES (?::phenomenon, ?, ?) RETURNING anomaly_id""",
                    anomaly.phenomenon(), anomaly.description(), step);
            for (var member : anomaly.members().entrySet()) {
                update("INSERT INTO anomaly_member VALUES (?, ?, ?, ?)",
                        id, runId, transaction(member.getKey()), member.getValue());
            }
        }
    }

    private Integer transaction(String label) {
        return label == null ? null : ids.transactions().get(label);
    }

    // ---- JDBC ----

    private int update(String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, values)) {
            return statement.executeUpdate();
        }
    }

    private int insertAndGetId(String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, values);
             ResultSet key = statement.executeQuery()) {
            key.next();
            return key.getInt(1);
        }
    }

    private static PreparedStatement prepare(Connection connection, String sql, Object... values) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        for (int i = 0; i < values.length; i++) {
            Object value = values[i] instanceof Enum<?> label ? label.name() : values[i];
            statement.setObject(i + 1, value);
        }
        return statement;
    }
}

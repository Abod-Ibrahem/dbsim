SET search_path TO dbsim;
BEGIN;

CREATE OR REPLACE PROCEDURE pg_temp.expect_error(p_sql text, p_label text)
LANGUAGE plpgsql AS $$
BEGIN
    BEGIN
        EXECUTE p_sql;
    EXCEPTION WHEN OTHERS THEN
        RAISE NOTICE 'OK  rejected: %  (%)', p_label, SQLERRM;
        RETURN;
    END;
    RAISE EXCEPTION 'FAIL: "%" was accepted but must be rejected', p_label;
END $$;

CALL pg_temp.expect_error($q$INSERT INTO app_user (full_name, email, password_hash) VALUES ('X', 'omar.saleh@stu.dbsim.ps', 'h')$q$, 'duplicate email');
CALL pg_temp.expect_error($q$INSERT INTO app_user (full_name, email, password_hash) VALUES ('X', 'OMAR.SALEH@stu.dbsim.ps', 'h')$q$, 'duplicate email, other case');
CALL pg_temp.expect_error($q$INSERT INTO app_user (full_name, email, password_hash) VALUES ('X', 'not-an-email', 'h')$q$, 'email domain');
CALL pg_temp.expect_error($q$INSERT INTO simulation (owner_id, name) VALUES (2, 'Lost update')$q$, 'duplicate simulation name for the same owner');
CALL pg_temp.expect_error($q$INSERT INTO simulation (owner_id, name) VALUES (99, 'Orphan')$q$, 'FK simulation.owner_id');
CALL pg_temp.expect_error($q$INSERT INTO data_item (simulation_id, item_key, initial_value) VALUES (1, 'A', '1')$q$, 'duplicate item key in a simulation');
CALL pg_temp.expect_error($q$INSERT INTO data_item (simulation_id, item_key, initial_value) VALUES (1, '9bad', '1')$q$, 'item key format');
CALL pg_temp.expect_error($q$INSERT INTO operation (transaction_id, item_id, seq_in_txn, schedule_position, op_type) VALUES (1, 1, 9, 20, 'WRITE')$q$, 'WRITE without a value');
CALL pg_temp.expect_error($q$INSERT INTO operation (transaction_id, item_id, seq_in_txn, schedule_position, op_type) VALUES (1, 1, 9, 20, 'COMMIT')$q$, 'COMMIT with a data item');
CALL pg_temp.expect_error($q$INSERT INTO operation (transaction_id, seq_in_txn, schedule_position, op_type) VALUES (1, 1, 20, 'ABORT')$q$, 'duplicate seq_in_txn');
CALL pg_temp.expect_error($q$INSERT INTO execution (simulation_id, started_by, concurrency_mode, isolation_level, engine_version) VALUES (1, 3, 'STRICT_2PL', 'SNAPSHOT', '0.1.0')$q$, 'SNAPSHOT under 2PL');
CALL pg_temp.expect_error($q$INSERT INTO execution (simulation_id, started_by, concurrency_mode, isolation_level, engine_version) VALUES (1, 3, 'MVCC_SSI', 'READ_COMMITTED', '0.1.0')$q$, 'SSI must be SERIALIZABLE');
CALL pg_temp.expect_error($q$UPDATE execution SET status = 'COMPLETED' WHERE execution_id = 9$q$, 'COMPLETED without finished_at');
CALL pg_temp.expect_error($q$UPDATE transaction_run SET status = 'COMMITTED' WHERE execution_id = 9 AND transaction_id = 13$q$, 'COMMITTED without commit_ts');
CALL pg_temp.expect_error($q$INSERT INTO dependency_edge (execution_id, source_txn_id, target_txn_id, edge_type, detected_step) VALUES (1, 1, 1, 'WW', 1)$q$, 'self dependency edge');
CALL pg_temp.expect_error($q$INSERT INTO dependency_edge (execution_id, source_txn_id, target_txn_id, edge_type, detected_step) VALUES (1, 1, 11, 'WW', 1)$q$, 'edge between runs of two executions');
CALL pg_temp.expect_error($q$INSERT INTO deadlock_member (deadlock_id, execution_id, transaction_id, cycle_position) VALUES (1, 6, 11, 3)$q$, 'deadlock member from another execution');
CALL pg_temp.expect_error($q$INSERT INTO audit_rule (rule_code, category, title, description, default_severity, required_input_level) VALUES ('C999', 'SCHEMA', 't', 'd', 'INFO', 1)$q$, 'rule code letter vs category');
CALL pg_temp.expect_error($q$INSERT INTO finding (audit_id, rule_code, object_ref, severity, explanation) VALUES (1, 'S001', 'shop.order_items', 'ERROR', 'dup')$q$, 'same rule + object twice in one audit');
CALL pg_temp.expect_error($q$UPDATE finding SET simulation_id = 8 WHERE finding_id = 1$q$, 'one simulation reproduces at most one finding');
CALL pg_temp.expect_error($q$DELETE FROM audit_rule WHERE rule_code = 'C001'$q$, 'delete a rule that findings use');

CALL pg_temp.expect_error($q$INSERT INTO operation (transaction_id, item_id, seq_in_txn, schedule_position, op_type) VALUES (1, 9, 9, 20, 'READ')$q$, 'item of another simulation');
CALL pg_temp.expect_error($q$INSERT INTO operation (transaction_id, seq_in_txn, schedule_position, op_type) VALUES (1, 9, 3, 'ABORT')$q$, 'schedule position already used');
CALL pg_temp.expect_error($q$INSERT INTO transaction_run (execution_id, transaction_id, start_ts) VALUES (1, 11, 1)$q$, 'run of a transaction from another simulation');
CALL pg_temp.expect_error($q$UPDATE execution_event SET message = 'tampered' WHERE execution_id = 1 AND step_no = 1 AND seq_in_step = 1$q$, 'update of an event');
CALL pg_temp.expect_error($q$DELETE FROM execution_event WHERE execution_id = 1 AND step_no = 4 AND seq_in_step = 3$q$, 'direct delete of an event');
CALL pg_temp.expect_error($q$INSERT INTO lock_event (execution_id, step_no, seq_in_step, item_id, lock_mode, lock_action) VALUES (1, 1, 2, 1, 'X', 'GRANT')$q$, 'lock_event on an OPERATION event');
CALL pg_temp.expect_error($q$INSERT INTO anomaly_member (anomaly_id, execution_id, transaction_id, member_role) VALUES (1, 6, 11, 'READER')$q$, 'anomaly members from two executions');
CALL pg_temp.expect_error($q$INSERT INTO audit (owner_id, input_level, previous_audit_id) VALUES (4, 1, 1)$q$, 're-audit of another user''s audit');

SAVEPOINT victim;
CALL pg_temp.expect_error($q$
    INSERT INTO deadlock (execution_id, victim_txn_id, detected_step) VALUES (1, 1, 6);
    SET CONSTRAINTS deadlock_victim_check IMMEDIATE$q$, 'deadlock with fewer than 2 members / victim not a member');
ROLLBACK TO SAVEPOINT victim;
SET CONSTRAINTS deadlock_victim_check DEFERRED;

DO $$
DECLARE v numeric;
BEGIN
    UPDATE finding SET status = 'FIXED' WHERE audit_id = 6 AND rule_code = 'N001';
    SELECT health_score INTO v FROM audit WHERE audit_id = 6;
    IF v <> 79.50 THEN RAISE EXCEPTION 'FAIL: rescored health % (expected 79.50)', v; END IF;
    RAISE NOTICE 'OK  finding status change re-scores the audit (70.50 -> 79.50)';

    UPDATE audit SET status = 'DONE' WHERE audit_id = 4;
    IF (SELECT completed_at IS NULL OR health_score <> 100 FROM audit WHERE audit_id = 4) THEN
        RAISE EXCEPTION 'FAIL: audit_finish trigger';
    END IF;
    RAISE NOTICE 'OK  audit_finish sets completed_at and health_score';

    DELETE FROM app_user WHERE user_id = 3;
    IF EXISTS (SELECT 1 FROM execution WHERE started_by = 3) OR EXISTS (SELECT 1 FROM audit WHERE owner_id = 3) THEN
        RAISE EXCEPTION 'FAIL: cascade delete left rows behind';
    END IF;
    RAISE NOTICE 'OK  deleting a user cascades to simulations, executions, events, audits';
END $$;

ROLLBACK;
DO $$ BEGIN RAISE NOTICE 'ALL SCHEMA SMOKE TESTS PASSED'; END $$;

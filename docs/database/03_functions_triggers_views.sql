SET search_path TO dbsim;

CREATE OR REPLACE FUNCTION fn_audit_health_score(p_audit_id integer)
RETURNS numeric(5,2)
LANGUAGE sql STABLE
SET search_path = dbsim, pg_temp
AS $$
    SELECT GREATEST(0, 100 - COALESCE(SUM(
               CASE f.severity
                   WHEN 'CRITICAL' THEN 25
                   WHEN 'ERROR'    THEN 10
                   WHEN 'WARNING'  THEN 3
                   ELSE 0.5
               END * f.confidence), 0))::numeric(5,2)
    FROM finding f
    WHERE f.audit_id = p_audit_id
      AND f.status NOT IN ('FIXED', 'FALSE_POSITIVE');
$$;

CREATE OR REPLACE FUNCTION fn_execution_throughput(p_execution_id integer)
RETURNS numeric
LANGUAGE sql STABLE
SET search_path = dbsim, pg_temp
AS $$
    SELECT CASE WHEN e.current_step = 0 THEN 0
                ELSE round((SELECT count(*) FROM transaction_run r
                            WHERE r.execution_id = e.execution_id AND r.status = 'COMMITTED')::numeric
                           / e.current_step, 3)
           END
    FROM execution e
    WHERE e.execution_id = p_execution_id;
$$;

CREATE OR REPLACE FUNCTION trg_set_updated_at() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END $$;

CREATE TRIGGER simulation_set_updated_at
    BEFORE UPDATE ON simulation
    FOR EACH ROW EXECUTE FUNCTION trg_set_updated_at();

CREATE OR REPLACE FUNCTION trg_operation_check() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
DECLARE
    v_sim integer;
BEGIN
    SELECT simulation_id INTO v_sim FROM sim_transaction WHERE transaction_id = NEW.transaction_id;

    IF NEW.item_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM data_item WHERE item_id = NEW.item_id AND simulation_id = v_sim) THEN
        RAISE EXCEPTION 'Operation % uses a data item of another simulation', NEW.operation_id
            USING ERRCODE = 'check_violation';
    END IF;

    IF EXISTS (
        SELECT 1 FROM operation o JOIN sim_transaction t USING (transaction_id)
        WHERE t.simulation_id = v_sim
          AND o.schedule_position = NEW.schedule_position
          AND o.operation_id <> NEW.operation_id) THEN
        RAISE EXCEPTION 'Schedule position % is already used in this simulation', NEW.schedule_position
            USING ERRCODE = 'unique_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER operation_check
    BEFORE INSERT OR UPDATE ON operation
    FOR EACH ROW EXECUTE FUNCTION trg_operation_check();

CREATE OR REPLACE FUNCTION trg_transaction_run_check() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM execution e JOIN sim_transaction t ON t.simulation_id = e.simulation_id
        WHERE e.execution_id = NEW.execution_id AND t.transaction_id = NEW.transaction_id) THEN
        RAISE EXCEPTION 'Transaction % does not belong to the simulation of execution %',
            NEW.transaction_id, NEW.execution_id USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER transaction_run_check
    BEFORE INSERT OR UPDATE OF execution_id, transaction_id ON transaction_run
    FOR EACH ROW EXECUTE FUNCTION trg_transaction_run_check();

CREATE OR REPLACE FUNCTION trg_event_append_only() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
BEGIN
    IF TG_OP = 'UPDATE' OR pg_trigger_depth() = 1 THEN
        RAISE EXCEPTION 'Execution events are append-only (% not allowed)', TG_OP
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN OLD;
END $$;

CREATE TRIGGER execution_event_append_only
    BEFORE UPDATE OR DELETE ON execution_event
    FOR EACH ROW EXECUTE FUNCTION trg_event_append_only();

CREATE OR REPLACE FUNCTION trg_event_subtype_check() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
DECLARE
    v_expected event_type := CASE TG_TABLE_NAME WHEN 'operation_event' THEN 'OPERATION'
                                                ELSE 'LOCK' END;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM execution_event
        WHERE execution_id = NEW.execution_id AND step_no = NEW.step_no
          AND seq_in_step = NEW.seq_in_step AND event_type = v_expected) THEN
        RAISE EXCEPTION '% row requires an execution_event with event_type = %',
            TG_TABLE_NAME, v_expected USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER operation_event_subtype_check
    BEFORE INSERT OR UPDATE ON operation_event
    FOR EACH ROW EXECUTE FUNCTION trg_event_subtype_check();

CREATE TRIGGER lock_event_subtype_check
    BEFORE INSERT OR UPDATE ON lock_event
    FOR EACH ROW EXECUTE FUNCTION trg_event_subtype_check();

CREATE OR REPLACE FUNCTION trg_deadlock_victim_check() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
BEGIN
    IF NEW.victim_txn_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM deadlock_member
        WHERE deadlock_id = NEW.deadlock_id AND transaction_id = NEW.victim_txn_id) THEN
        RAISE EXCEPTION 'Deadlock victim % is not a member of deadlock %',
            NEW.victim_txn_id, NEW.deadlock_id USING ERRCODE = 'check_violation';
    END IF;
    IF (SELECT count(*) FROM deadlock_member WHERE deadlock_id = NEW.deadlock_id) < 2 THEN
        RAISE EXCEPTION 'Deadlock % must have at least two members', NEW.deadlock_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;

CREATE CONSTRAINT TRIGGER deadlock_victim_check
    AFTER INSERT OR UPDATE ON deadlock
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION trg_deadlock_victim_check();

CREATE OR REPLACE FUNCTION trg_anomaly_member_check() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM anomaly_member
        WHERE anomaly_id = NEW.anomaly_id AND execution_id <> NEW.execution_id) THEN
        RAISE EXCEPTION 'All members of anomaly % must belong to one execution', NEW.anomaly_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER anomaly_member_check
    BEFORE INSERT OR UPDATE ON anomaly_member
    FOR EACH ROW EXECUTE FUNCTION trg_anomaly_member_check();

CREATE OR REPLACE FUNCTION trg_audit_previous_check() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
BEGIN
    IF NEW.previous_audit_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM audit
        WHERE audit_id = NEW.previous_audit_id AND owner_id = NEW.owner_id
          AND created_at <= NEW.created_at) THEN
        RAISE EXCEPTION 'A re-audit must refer to an earlier audit of the same user'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER audit_previous_check
    BEFORE INSERT OR UPDATE OF previous_audit_id, owner_id ON audit
    FOR EACH ROW EXECUTE FUNCTION trg_audit_previous_check();

CREATE OR REPLACE FUNCTION trg_audit_finish() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
BEGIN
    IF NEW.status = 'DONE' AND OLD.status IS DISTINCT FROM 'DONE' THEN
        NEW.health_score := fn_audit_health_score(NEW.audit_id);
        NEW.completed_at := COALESCE(NEW.completed_at, now());
    ELSIF NEW.status = 'FAILED' AND OLD.status IS DISTINCT FROM 'FAILED' THEN
        NEW.completed_at := COALESCE(NEW.completed_at, now());
        NEW.health_score := NULL;
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER audit_finish
    BEFORE UPDATE OF status ON audit
    FOR EACH ROW EXECUTE FUNCTION trg_audit_finish();

CREATE OR REPLACE FUNCTION trg_finding_rescore() RETURNS trigger
LANGUAGE plpgsql
SET search_path = dbsim, pg_temp
AS $$
BEGIN
    UPDATE audit SET health_score = fn_audit_health_score(audit_id)
    WHERE audit_id = COALESCE(NEW.audit_id, OLD.audit_id) AND status = 'DONE';
    RETURN NULL;
END $$;

CREATE TRIGGER finding_rescore
    AFTER INSERT OR UPDATE OF status, severity, confidence OR DELETE ON finding
    FOR EACH ROW EXECUTE FUNCTION trg_finding_rescore();

CREATE OR REPLACE VIEW v_execution_summary AS
SELECT e.execution_id,
       e.simulation_id,
       s.name                                                         AS simulation_name,
       e.started_by,
       e.concurrency_mode,
       e.isolation_level,
       e.deadlock_policy,
       e.status,
       e.current_step,
       e.is_serializable,
       e.started_at,
       e.finished_at,
       (SELECT count(*) FROM transaction_run r
         WHERE r.execution_id = e.execution_id)                       AS txn_count,
       (SELECT count(*) FROM transaction_run r
         WHERE r.execution_id = e.execution_id AND r.status = 'COMMITTED') AS commit_count,
       (SELECT count(*) FROM transaction_run r
         WHERE r.execution_id = e.execution_id AND r.status = 'ABORTED')   AS abort_count,
       (SELECT count(*) FROM lock_event l
         WHERE l.execution_id = e.execution_id AND l.lock_action = 'WAIT') AS wait_count,
       (SELECT count(*) FROM deadlock d
         WHERE d.execution_id = e.execution_id)                       AS deadlock_count,
       (SELECT count(DISTINCT am.anomaly_id) FROM anomaly_member am
         WHERE am.execution_id = e.execution_id)                      AS anomaly_count,
       fn_execution_throughput(e.execution_id)                        AS throughput
FROM execution e
JOIN simulation s ON s.simulation_id = e.simulation_id;

CREATE OR REPLACE VIEW v_audit_report AS
SELECT a.audit_id,
       a.owner_id,
       a.input_level,
       a.status,
       a.health_score,
       a.created_at,
       a.completed_at,
       count(f.finding_id)                                            AS finding_count,
       count(f.finding_id) FILTER (WHERE f.severity = 'CRITICAL')     AS critical_count,
       count(f.finding_id) FILTER (WHERE f.severity = 'ERROR')        AS error_count,
       count(f.finding_id) FILTER (WHERE f.severity = 'WARNING')      AS warning_count,
       count(f.finding_id) FILTER (WHERE f.severity = 'INFO')         AS info_count,
       count(f.finding_id) FILTER (WHERE f.status = 'OPEN')           AS open_count
FROM audit a
LEFT JOIN finding f ON f.audit_id = a.audit_id
GROUP BY a.audit_id;

CREATE OR REPLACE VIEW v_finding_detail AS
SELECT f.finding_id,
       f.audit_id,
       a.owner_id,
       f.rule_code,
       r.category,
       r.title          AS rule_title,
       f.object_ref,
       f.severity,
       f.status,
       f.confidence,
       f.confirmed_on_pg,
       f.explanation,
       f.fix_sql,
       f.simulation_id
FROM finding f
JOIN audit a      ON a.audit_id = f.audit_id
JOIN audit_rule r ON r.rule_code = f.rule_code;

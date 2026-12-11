package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.IsolationLevel;
import edu.najah.dbsim.model.LockAction;
import edu.najah.dbsim.model.LockMode;
import edu.najah.dbsim.model.OpOutcome;
import edu.najah.dbsim.model.OpType;
import edu.najah.dbsim.model.TxnStatus;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Strict 2PL: values change in place, and write locks are kept until COMMIT or ABORT. */
final class TwoPhaseLocking implements ConcurrencyControl {

    /** A value and the write that made it. Write 0 is the starting value. */
    private record Value(String text, int write, String writer) {
    }

    private record Undo(String item, Value oldValue) {
    }

    private final Engine engine;
    private final IsolationLevel isolation;
    private final DeadlockPolicy policy;
    private final LockTable locks;
    private final Map<String, Value> values = new TreeMap<>(NaturalOrder.LABELS);
    private final Map<String, Deque<Undo>> undoLogs = new HashMap<>();
    private int writes;

    TwoPhaseLocking(Engine engine, SimulationDef def, RunSettings settings) {
        this.engine = engine;
        isolation = settings.isolation();
        policy = settings.deadlockPolicy();
        locks = new LockTable(def.items());
        def.items().forEach(item -> values.put(item.key(), new Value(item.value(), 0, null)));
    }

    @Override
    public boolean execute(Txn txn, OpDef op) {
        boolean locked = switch (op.type()) {
            // Read Uncommitted reads without a lock, so it may see a value that is not committed.
            case READ -> isolation == IsolationLevel.READ_UNCOMMITTED || acquire(txn, op, LockMode.S);
            default -> acquire(txn, op, LockMode.X);
        };
        if (!locked) {
            return false;
        }
        if (op.type() == OpType.READ) {
            read(txn, op);
        } else {
            write(txn, op);
        }
        return true;
    }

    private void read(Txn txn, OpDef op) {
        Value value = values.get(op.item());
        engine.operation(txn, op, OpOutcome.EXECUTED, txn.label + " " + op + " = " + value.text(),
                value.text(), null);
        engine.remember(new Action(engine.step, txn.label, OpType.READ, op.item(), value.write(), value.writer()));
        // Read Committed keeps a read lock only for the read itself.
        if (isolation == IsolationLevel.READ_COMMITTED && locks.held(txn.label, op.item()) == LockMode.S) {
            release(txn, op.item());
            grantWaiting(op.item());
        }
    }

    private void write(Txn txn, OpDef op) {
        undoLogs.computeIfAbsent(txn.label, l -> new ArrayDeque<>()).push(new Undo(op.item(), values.get(op.item())));
        values.put(op.item(), new Value(op.value(), ++writes, txn.label));
        engine.remember(new Action(engine.step, txn.label, OpType.WRITE, op.item(), writes, txn.label));
        engine.operation(txn, op, OpOutcome.EXECUTED, txn.label + " " + op, null, null);
    }

    /** Gets the lock now and returns true, or makes the transaction wait or abort and returns false. */
    private boolean acquire(Txn txn, OpDef op, LockMode mode) {
        String item = op.item();
        LockMode held = locks.held(txn.label, item);
        if (held == LockMode.X || held == mode) {
            return true;
        }
        Set<String> blockers = locks.blockers(txn.label, item, mode);
        if (blockers.isEmpty()) {
            locks.grant(txn.label, item, mode);
            granted(txn.label, item, mode, held != null);
            return true;
        }
        if (policy == DeadlockPolicy.WAIT_DIE
                && blockers.stream().anyMatch(b -> engine.txn(b).isOlderThan(txn))) {
            request(txn, item, mode, blockers);
            engine.operation(txn, op, OpOutcome.REJECTED, txn.label + " " + op + " is rejected", null, null);
            engine.abort(txn, EventType.ABORT, "wait-die",
                    txn.label + " is younger than the transaction it would wait for, so it aborts (Wait-Die)", "{}");
            return false;
        }
        if (policy == DeadlockPolicy.WOUND_WAIT) {
            List<String> younger = blockers.stream().filter(b -> txn.isOlderThan(engine.txn(b))).toList();
            if (!younger.isEmpty()) {
                request(txn, item, mode, blockers);
                younger.forEach(victim -> wound(engine.txn(victim), txn));
                return acquire(txn, op, mode);
            }
        }
        waitFor(txn, op, mode, held != null, blockers);
        return false;
    }

    private void waitFor(Txn txn, OpDef op, LockMode mode, boolean upgrade, Set<String> blockers) {
        int position = locks.enqueue(txn.label, op.item(), mode);
        String names = String.join(", ", blockers);
        String message = upgrade
                ? txn.label + " requests upgrade S to X on " + op.item() + " and waits for " + names
                : txn.label + " waits for " + mode + "(" + op.item() + "), blocked by " + names;
        engine.emit(new EngineEvent(EventType.LOCK, txn.label, message + " (queue position " + position + ")",
                upgrade ? "{\"upgrade\": true}" : "{}", null,
                new EngineEvent.LockInfo(op.item(), mode, LockAction.WAIT, position)));
        engine.operation(txn, op, OpOutcome.BLOCKED, txn.label + " " + op + " is blocked", null, null);
        txn.status = TxnStatus.BLOCKED;
    }

    private void request(Txn txn, String item, LockMode mode, Set<String> blockers) {
        lockEvent(txn.label, item, mode, LockAction.REQUEST, txn.label + " requests " + mode + "(" + item
                + "), blocked by " + String.join(", ", blockers));
    }

    private void wound(Txn victim, Txn older) {
        engine.abort(victim, EventType.ABORT, "wounded",
                victim.label + " is younger than " + older.label + ", so it is wounded and aborts (Wound-Wait)", "{}");
    }

    /**
     * An upgrade jumps the queue, so a transaction behind it suddenly waits for it.
     * If that breaks the prevention rule, the younger of the two aborts.
     */
    void enforcePrevention() {
        boolean again = true;
        while (again) {
            again = false;
            for (Wait wait : locks.waits()) {
                Txn waiter = engine.txn(wait.waiter());
                Txn holder = engine.txn(wait.holder());
                if (policy == DeadlockPolicy.WAIT_DIE && holder.isOlderThan(waiter)) {
                    engine.abort(waiter, EventType.ABORT, "wait-die", waiter.label + " is younger than "
                            + holder.label + ", so it aborts (Wait-Die)", "{}");
                    again = true;
                } else if (policy == DeadlockPolicy.WOUND_WAIT && waiter.isOlderThan(holder)) {
                    wound(holder, waiter);
                    again = true;
                }
                if (again) {
                    break;
                }
            }
        }
    }

    @Override
    public void commit(Txn txn) {
        undoLogs.remove(txn.label);
        releaseAll(txn);
    }

    @Override
    public void abort(Txn txn) {
        Deque<Undo> log = undoLogs.remove(txn.label);
        if (log != null) {
            log.forEach(undo -> values.put(undo.item(), undo.oldValue()));
        }
        locks.cancel(txn.label);
        releaseAll(txn);
    }

    private void releaseAll(Txn txn) {
        for (String item : locks.items()) {
            if (locks.held(txn.label, item) != null) {
                release(txn, item);
            }
        }
        // Cancelling a waiting request can also free the queue behind it, so look at every item.
        locks.items().forEach(this::grantWaiting);
    }

    private void release(Txn txn, String item) {
        LockMode mode = locks.release(txn.label, item);
        lockEvent(txn.label, item, mode, LockAction.RELEASE, txn.label + " releases " + mode + "(" + item + ")");
    }

    private void grantWaiting(String item) {
        for (LockTable.Request r = locks.grantNext(item); r != null; r = locks.grantNext(item)) {
            granted(r.txn(), item, r.mode(), r.upgrade());
            engine.txn(r.txn()).status = TxnStatus.ACTIVE;
        }
    }

    private void granted(String txn, String item, LockMode mode, boolean upgrade) {
        lockEvent(txn, item, mode, upgrade ? LockAction.UPGRADE : LockAction.GRANT,
                upgrade ? txn + " upgrade granted: " + mode + "(" + item + ")"
                        : txn + " is granted " + mode + "(" + item + ")");
    }

    private void lockEvent(String txn, String item, LockMode mode, LockAction action, String message) {
        engine.emit(new EngineEvent(EventType.LOCK, txn, message, "{}", null,
                new EngineEvent.LockInfo(item, mode, action, null)));
    }

    @Override
    public Set<Wait> waits() {
        return locks.waits();
    }

    @Override
    public Map<String, String> values() {
        Map<String, String> result = new TreeMap<>(NaturalOrder.LABELS);
        values.forEach((item, value) -> result.put(item, value.text()));
        return Collections.unmodifiableMap(result);
    }

    @Override
    public List<EngineState.Lock> locks() {
        return locks.snapshot();
    }

    @Override
    public List<EngineState.Version> versions() {
        return List.of();
    }
}

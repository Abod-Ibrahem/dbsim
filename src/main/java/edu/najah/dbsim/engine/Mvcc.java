package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.IsolationLevel;
import edu.najah.dbsim.model.OpOutcome;
import edu.najah.dbsim.model.OpType;
import edu.najah.dbsim.model.TxnStatus;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** MVCC: every write makes a new version, and reads never wait. */
final class Mvcc implements ConcurrencyControl {

    private static final class Version {
        final int number;
        /** The number of the write among all writes of the run, for the analysis. */
        final int write;
        final String value;
        final Txn writer;
        final int createdStep;
        Integer commitTs;

        Version(int number, int write, String value, Txn writer, int createdStep, Integer commitTs) {
            this.number = number;
            this.write = write;
            this.value = value;
            this.writer = writer;
            this.createdStep = createdStep;
            this.commitTs = commitTs;
        }

        boolean isAborted() {
            return writer != null && writer.status == TxnStatus.ABORTED;
        }
    }

    private final Engine engine;
    /** Snapshot takes one snapshot per transaction, and Read Committed one per operation. */
    private final boolean snapshotPerTransaction;
    private int writes;
    private final Map<String, List<Version>> chains = new TreeMap<>(NaturalOrder.LABELS);
    /** The wait of each waiting transaction, by its label. */
    private final Map<String, Wait> waiting = new TreeMap<>(NaturalOrder.LABELS);

    Mvcc(Engine engine, SimulationDef def, IsolationLevel isolation) {
        this.engine = engine;
        snapshotPerTransaction = isolation == IsolationLevel.SNAPSHOT;
        def.items().forEach(item -> chains.put(item.key(),
                new ArrayList<>(List.of(new Version(0, 0, item.value(), null, 0, 0)))));
    }

    @Override
    public boolean execute(Txn txn, OpDef op) {
        if (op.type() == OpType.READ) {
            read(txn, op);
            return true;
        }
        return write(txn, op);
    }

    /** The snapshot contains every commit of the earlier steps. */
    private int snapshot(Txn txn) {
        return (snapshotPerTransaction ? txn.startTs : engine.step) - 1;
    }

    private void read(Txn txn, OpDef op) {
        Version seen = null;
        for (Version version : chains.get(op.item())) {
            boolean committedInTime = version.commitTs != null && version.commitTs <= snapshot(txn);
            if (version.writer == txn || committedInTime) {
                seen = version;
            }
        }
        engine.operation(txn, op, OpOutcome.EXECUTED, txn.label + " " + op + " = " + seen.value
                + (seen.number == 0 ? " (initial version)" : " (version " + seen.number + ")"),
                seen.value, seen.number);
        engine.remember(new Action(engine.step, txn.label, OpType.READ, op.item(), seen.write,
                seen.writer == null ? null : seen.writer.label));
    }

    private boolean write(Txn txn, OpDef op) {
        List<Version> chain = chains.get(op.item());
        for (Version version : chain) {
            if (version.commitTs == null && version.writer != txn && !version.isAborted()) {
                waiting.put(txn.label, new Wait(txn.label, version.writer.label, op.item()));
                txn.status = TxnStatus.BLOCKED;
                engine.operation(txn, op, OpOutcome.BLOCKED, txn.label + " " + op + " waits for the uncommitted "
                        + "version of " + op.item() + " by " + version.writer.label, null, null);
                return false;
            }
        }
        if (snapshotPerTransaction && chain.stream().anyMatch(v -> v.commitTs != null && v.commitTs > snapshot(txn))) {
            engine.operation(txn, op, OpOutcome.REJECTED, txn.label + " " + op + " is rejected: "
                    + op.item() + " was changed after the snapshot of " + txn.label, null, null);
            serializationFailure(txn);
            return false;
        }
        Version version = new Version(chain.size(), ++writes, op.value(), txn, engine.step, null);
        chain.add(version);
        engine.remember(new Action(engine.step, txn.label, OpType.WRITE, op.item(), version.write, txn.label));
        engine.operation(txn, op, OpOutcome.EXECUTED,
                txn.label + " " + op + " creates version " + version.number, null, null);
        return true;
    }

    private void serializationFailure(Txn txn) {
        engine.abort(txn, EventType.ABORT, "serialization failure",
                txn.label + " aborts: another transaction changed the same item first", "{}");
    }

    @Override
    public void commit(Txn txn) {
        chains.values().forEach(chain -> chain.stream().filter(v -> v.writer == txn)
                .forEach(v -> v.commitTs = engine.step));
        for (String label : waitersFor(txn)) {
            if (snapshotPerTransaction) {
                // The item was changed after the snapshot of the waiting writer, so it cannot go on.
                serializationFailure(engine.txn(label));
            } else {
                wake(label, txn.label + " committed, and Read Committed lets it write on top");
            }
        }
    }

    @Override
    public void abort(Txn txn) {
        waiting.remove(txn.label);
        waitersFor(txn).forEach(label -> wake(label, txn.label + " aborted"));
    }

    private List<String> waitersFor(Txn txn) {
        return waiting.values().stream().filter(w -> w.holder().equals(txn.label)).map(Wait::waiter).toList();
    }

    private void wake(String label, String reason) {
        waiting.remove(label);
        engine.txn(label).status = TxnStatus.ACTIVE;
        engine.emit(EngineEvent.simple(EventType.STATUS_CHANGE, label, label + " resumes: " + reason,
                "{\"from\": \"BLOCKED\", \"to\": \"ACTIVE\"}"));
    }

    @Override
    public Set<Wait> waits() {
        return new LinkedHashSet<>(waiting.values());
    }

    /** The newest committed value of each item. */
    @Override
    public Map<String, String> values() {
        Map<String, String> result = new TreeMap<>(NaturalOrder.LABELS);
        chains.forEach((item, chain) -> chain.stream().filter(v -> v.commitTs != null)
                .forEach(v -> result.put(item, v.value)));
        return Collections.unmodifiableMap(result);
    }

    @Override
    public List<EngineState.Lock> locks() {
        return List.of();
    }

    @Override
    public List<EngineState.Version> versions() {
        List<EngineState.Version> result = new ArrayList<>();
        chains.forEach((item, chain) -> chain.forEach(v -> result.add(new EngineState.Version(item, v.number, v.value,
                v.writer == null ? null : v.writer.label, v.createdStep, v.commitTs, v.isAborted()))));
        return List.copyOf(result);
    }
}

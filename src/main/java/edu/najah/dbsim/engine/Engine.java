package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.OpOutcome;
import edu.najah.dbsim.model.TxnStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs a simulation one operation at a time. It knows nothing about screens or the database, and the
 * same input always gives the same result.
 */
public final class Engine {

    private final SimulationDef def;
    private final Map<String, Txn> txns = new LinkedHashMap<>();
    private final ConcurrencyControl control;
    private List<EngineEvent> events = new ArrayList<>();
    int step;

    public Engine(SimulationDef def, RunSettings settings) {
        List<String> problems = SimulationValidator.check(def);
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", problems));
        }
        this.def = def;
        def.transactions().stream().sorted(Comparator.comparing(TxnDef::label, NaturalOrder.LABELS))
                .forEach(t -> txns.put(t.label(), new Txn(t)));
        control = new TwoPhaseLocking(this, def);
    }

    public StepResult step() {
        if (isFinished()) {
            throw new IllegalStateException("The run is already finished");
        }
        step++;
        events = new ArrayList<>();
        OpRef ref = nextOperation();
        Txn txn = txns.get(ref.txn());
        OpDef op = def.operation(ref);
        if (txn.startTs == null) {
            txn.startTs = step;
        }
        switch (op.type()) {
            case COMMIT -> commit(txn);
            case ABORT -> {
                txn.next++;
                abort(txn, EventType.ABORT, "user abort", txn.label + " aborts", "{}");
            }
            default -> {
                if (control.execute(txn, op)) {
                    txn.next++;
                }
            }
        }
        return new StepResult(state(), List.copyOf(events));
    }

    /** The first operation in the schedule whose transaction is active and has reached it. */
    private OpRef nextOperation() {
        for (OpRef ref : def.schedule()) {
            Txn txn = txns.get(ref.txn());
            if (txn.status == TxnStatus.ACTIVE && ref.seq() == txn.next + 1) {
                return ref;
            }
        }
        throw new IllegalStateException("No transaction can continue");
    }

    private void commit(Txn txn) {
        txn.next++;
        txn.status = TxnStatus.COMMITTED;
        txn.commitTs = step;
        emit(EngineEvent.simple(EventType.COMMIT, txn.label, txn.label + " commits", "{}"));
        control.commit(txn);
    }

    void abort(Txn txn, EventType type, String reason, String message, String details) {
        txn.status = TxnStatus.ABORTED;
        txn.abortReason = reason;
        emit(EngineEvent.simple(type, txn.label, message, details));
        control.abort(txn);
    }

    Txn txn(String label) {
        return txns.get(label);
    }

    void emit(EngineEvent event) {
        events.add(event);
    }

    void operation(Txn txn, OpDef op, OpOutcome outcome, String message, String valueRead, Integer versionRead) {
        emit(new EngineEvent(EventType.OPERATION, txn.label, message, "{}",
                new EngineEvent.OperationInfo(op.seq(), op.item(), outcome, valueRead, versionRead), null));
    }

    public boolean isFinished() {
        return txns.values().stream().allMatch(Txn::isFinished);
    }

    public EngineState state() {
        List<Wait> waits = List.copyOf(control.waits());
        List<EngineState.Txn> transactions = txns.values().stream().map(t -> new EngineState.Txn(t.label, t.status,
                t.startTs, t.commitTs, t.abortReason, t.next + 1,
                waits.stream().filter(w -> w.waiter().equals(t.label)).map(Wait::holder).distinct().toList())).toList();
        return new EngineState(step, isFinished(), transactions, control.values(), control.locks(),
                control.versions(), List.of(), List.of());
    }
}

package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.OpOutcome;
import edu.najah.dbsim.model.OpType;
import edu.najah.dbsim.model.TxnStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Runs a simulation one operation at a time. It knows nothing about screens or the database, and the
 * same input always gives the same result.
 */
public final class Engine {

    public static final String VERSION = "1.0.0";

    private final SimulationDef def;
    private final Map<String, Txn> txns = new LinkedHashMap<>();
    private final List<Action> history = new ArrayList<>();
    private final RunSettings settings;
    private final ConcurrencyControl control;
    private final List<EngineState.WaitEdge> waitEdges = new ArrayList<>();
    private final List<EngineState.Deadlock> deadlocks = new ArrayList<>();
    private Analysis analysis;
    private List<EngineEvent> events = new ArrayList<>();
    int step;

    public Engine(SimulationDef def, RunSettings settings) {
        List<String> problems = SimulationValidator.check(def);
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", problems));
        }
        this.def = def;
        this.settings = settings;
        def.transactions().stream().sorted(Comparator.comparing(TxnDef::label, NaturalOrder.LABELS))
                .forEach(t -> txns.put(t.label(), new Txn(t)));
        control = settings.mode() == ConcurrencyMode.STRICT_2PL
                ? new TwoPhaseLocking(this, def, settings) : new Mvcc(this, def, settings.isolation());
    }

    /** A new engine that has already run this many steps. */
    public static Engine replay(SimulationDef def, RunSettings settings, int steps) {
        Engine engine = new Engine(def, settings);
        for (int i = 0; i < steps; i++) {
            engine.step();
        }
        return engine;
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
        handleWaiting();
        if (isFinished()) {
            analysis = Analyzer.analyze(history);
            for (Anomaly anomaly : analysis.anomalies()) {
                emit(EngineEvent.simple(EventType.ANOMALY_DETECTED, null, anomaly.description(),
                        "{\"phenomenon\": \"" + anomaly.phenomenon() + "\"}"));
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
        remember(new Action(step, txn.label, OpType.COMMIT, null, 0, null));
        control.commit(txn);
    }

    void abort(Txn txn, EventType type, String reason, String message, String details) {
        txn.status = TxnStatus.ABORTED;
        txn.abortReason = reason;
        emit(EngineEvent.simple(type, txn.label, message, details));
        remember(new Action(step, txn.label, OpType.ABORT, null, 0, null));
        control.abort(txn);
    }

    /** Prevents deadlocks, or finds and breaks them, depending on the settings. */
    private void handleWaiting() {
        updateWaitEdges();
        if (settings.deadlockPolicy() != DeadlockPolicy.DETECT_YOUNGEST) {
            ((TwoPhaseLocking) control).enforcePrevention();
            updateWaitEdges();
            return;
        }
        for (List<String> cycle = findDeadlock(); !cycle.isEmpty(); cycle = findDeadlock()) {
            Txn victim = cycle.stream().map(txns::get).max(Comparator.comparing(t -> t.startTs)).orElseThrow();
            String path = String.join(" -> ", cycle) + " -> " + cycle.getFirst();
            emit(EngineEvent.simple(EventType.DEADLOCK_DETECTED, null, "Deadlock detected: " + path,
                    cycle.stream().map(l -> "\"" + l + "\"").collect(Collectors.joining(", ", "{\"cycle\": [", "]}"))));
            deadlocks.add(new EngineState.Deadlock(List.copyOf(cycle), victim.label, step));
            abort(victim, EventType.VICTIM_ABORTED, "deadlock victim",
                    victim.label + " aborted as deadlock victim (youngest)",
                    "{\"policy\": \"" + settings.deadlockPolicy() + "\"}");
            updateWaitEdges();
        }
    }

    private List<String> findDeadlock() {
        Graph graph = new Graph();
        control.waits().forEach(w -> graph.add(w.waiter(), w.holder()));
        return graph.findCycle();
    }

    /** Adds the new waits to the list of edges, and marks the ones that ended in this step. */
    private void updateWaitEdges() {
        Set<Wait> added = new LinkedHashSet<>(control.waits());
        for (int i = 0; i < waitEdges.size(); i++) {
            EngineState.WaitEdge edge = waitEdges.get(i);
            if (edge.resolvedStep() == null && !added.remove(new Wait(edge.waiter(), edge.holder(), edge.item()))) {
                waitEdges.set(i, new EngineState.WaitEdge(edge.waiter(), edge.holder(), edge.item(),
                        edge.detectedStep(), step));
            }
        }
        added.forEach(w -> waitEdges.add(new EngineState.WaitEdge(w.waiter(), w.holder(), w.item(), step, null)));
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

    void remember(Action action) {
        history.add(action);
    }

    /** The result of the finished run, or null before that. */
    public Analysis analysis() {
        return analysis;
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
                control.versions(), waitEdges, deadlocks);
    }
}

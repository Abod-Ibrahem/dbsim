package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.TxnStatus;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs a simulation one operation at a time. It knows nothing about screens or the database, and the
 * same input always gives the same result.
 */
public final class Engine {

    private final EngineState state;

    public Engine(SimulationDef def, RunSettings settings) {
        List<String> problems = SimulationValidator.check(def);
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", problems));
        }
        state = start(def, settings);
    }

    /** Runs the next step. Only for a run that is not finished. */
    public StepResult step() {
        throw new UnsupportedOperationException("Steps come with issue #13");
    }

    public EngineState state() {
        return state;
    }

    public boolean isFinished() {
        return state.finished();
    }

    private static EngineState start(SimulationDef def, RunSettings settings) {
        List<ItemDef> items = def.items().stream()
                .sorted(Comparator.comparing(ItemDef::key, NaturalOrder.LABELS)).toList();
        List<EngineState.Txn> transactions = def.transactions().stream()
                .sorted(Comparator.comparing(TxnDef::label, NaturalOrder.LABELS))
                .map(t -> new EngineState.Txn(t.label(), TxnStatus.ACTIVE, null, null, null, 1, List.of())).toList();
        Map<String, String> values = new LinkedHashMap<>();
        items.forEach(i -> values.put(i.key(), i.value()));
        boolean locking = settings.mode() == ConcurrencyMode.STRICT_2PL;
        List<EngineState.Lock> locks = !locking ? List.of() : items.stream()
                .map(i -> new EngineState.Lock(i.key(), Map.of(), List.of())).toList();
        List<EngineState.Version> versions = locking ? List.of() : items.stream()
                .map(i -> new EngineState.Version(i.key(), 0, i.value(), null, 0, 0, false)).toList();
        return new EngineState(0, false, transactions, values, locks, versions, List.of(), List.of());
    }
}

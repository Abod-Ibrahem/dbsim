package edu.najah.dbsim.engine;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.LockAction;
import edu.najah.dbsim.model.LockMode;
import edu.najah.dbsim.model.OpOutcome;
import edu.najah.dbsim.model.TxnStatus;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EngineStateTest {

    /** Step 4 of sample run 6 ("Classic deadlock"): T2 is aborted, so T1 gets the lock on B. */
    private static EngineState deadlockState() {
        return new EngineState(4, false,
                List.of(new EngineState.Txn("T1", TxnStatus.ACTIVE, 1, null, null, 2, List.of()),
                        new EngineState.Txn("T2", TxnStatus.ABORTED, 2, null, "deadlock victim", 2, List.of())),
                Map.of("A", "1", "B", "0"),
                List.of(new EngineState.Lock("A", Map.of("T1", LockMode.X), List.of()),
                        new EngineState.Lock("B", Map.of("T1", LockMode.X), List.of())),
                List.of(),
                List.of(new EngineState.WaitEdge("T1", "T2", "B", 3, 4),
                        new EngineState.WaitEdge("T2", "T1", "A", 4, 4)),
                List.of(new EngineState.Deadlock(List.of("T1", "T2"), "T2", 4)));
    }

    @Test
    void partsAreFoundByName() {
        EngineState state = deadlockState();
        assertEquals("deadlock victim", state.transaction("T2").abortReason());
        assertEquals(Map.of("T1", LockMode.X), state.lock("B").holders());
        assertThrows(IllegalArgumentException.class, () -> state.transaction("T9"));
        assertThrows(IllegalArgumentException.class, () -> state.lock("Z"));
    }

    @Test
    void stateDoesNotChangeWhenTheListsItWasMadeFromChange() {
        List<EngineState.Deadlock> deadlocks = new ArrayList<>();
        Map<String, String> values = new LinkedHashMap<>(Map.of("A", "1"));
        Map<String, LockMode> holders = new LinkedHashMap<>(Map.of("T1", LockMode.S));
        EngineState state = new EngineState(1, false, List.of(), values,
                List.of(new EngineState.Lock("A", holders, List.of())), List.of(), List.of(), deadlocks);

        deadlocks.add(new EngineState.Deadlock(List.of("T1", "T2"), "T2", 1));
        values.put("A", "2");
        holders.clear();

        assertEquals(List.of(), state.deadlocks());
        assertEquals(Map.of("A", "1"), state.values());
        assertEquals(Map.of("T1", LockMode.S), state.lock("A").holders());
        assertThrows(UnsupportedOperationException.class, () -> state.values().put("A", "3"));
    }

    @Test
    void valuesKeepTheirOrder() {
        Map<String, String> values = new LinkedHashMap<>();
        for (String item : List.of("A2", "A10", "B")) {
            values.put(item, "0");
        }
        EngineState state = new EngineState(0, false, List.of(), values, List.of(), List.of(), List.of(), List.of());
        assertEquals(List.of("A2", "A10", "B"), List.copyOf(state.values().keySet()));
    }

    @Test
    void stepResultHoldsTheStateAndWhatHappened() {
        List<EngineEvent> events = new ArrayList<>();
        events.add(new EngineEvent(EventType.LOCK, "T2", "T2 waits for X(A) held by T1", "{}", null,
                new EngineEvent.LockInfo("A", LockMode.X, LockAction.WAIT, 1)));
        events.add(new EngineEvent(EventType.OPERATION, "T2", "T2 WRITE(A, 2) is blocked", "{}",
                new EngineEvent.OperationInfo(2, "A", OpOutcome.BLOCKED, null, null), null));
        events.add(new EngineEvent(EventType.DEADLOCK_DETECTED, null, "Deadlock detected: T1 -> T2 -> T1",
                "{\"cycle\": [\"T1\", \"T2\"]}", null, null));
        StepResult result = new StepResult(deadlockState(), events);
        events.clear();

        assertEquals(4, result.state().step());
        assertEquals(List.of(EventType.LOCK, EventType.OPERATION, EventType.DEADLOCK_DETECTED),
                result.events().stream().map(EngineEvent::type).toList());
    }
}

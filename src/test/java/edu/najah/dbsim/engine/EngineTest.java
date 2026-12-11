package edu.najah.dbsim.engine;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.IsolationLevel;
import edu.najah.dbsim.model.LockAction;
import edu.najah.dbsim.model.LockMode;
import edu.najah.dbsim.model.OpOutcome;
import edu.najah.dbsim.model.TxnStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class EngineTest {

    private static final RunSettings LOCKING = new RunSettings(ConcurrencyMode.STRICT_2PL,
            IsolationLevel.SERIALIZABLE, DeadlockPolicy.DETECT_YOUNGEST);
    private static final SimulationDef DEADLOCK = Sim.of(Map.of("A", "0", "B", "0"),
            "W1(A,1) W2(B,2) W1(B,1) W2(A,2) C1 C2");

    @Test
    void aNewRunIsAtStepZero() {
        EngineState state = new Engine(DEADLOCK, LOCKING).state();
        assertEquals(0, state.step());
        assertFalse(state.finished());
        assertEquals(Map.of("A", "0", "B", "0"), state.values());
        assertEquals(new EngineState.Txn("T1", TxnStatus.ACTIVE, null, null, null, 1, List.of()),
                state.transaction("T1"));
    }

    @Test
    void lockingStartsWithFreeItemsAndNoVersions() {
        EngineState state = new Engine(DEADLOCK, LOCKING).state();
        assertEquals(List.of(new EngineState.Lock("A", Map.of(), List.of()),
                new EngineState.Lock("B", Map.of(), List.of())), state.locks());
        assertEquals(List.of(), state.versions());
    }

    @Test
    void namesAreInNaturalOrder() {
        EngineState state = new Engine(Sim.of(Map.of("A10", "0", "A2", "0"), "R10(A2) R2(A10) C10 C2"), LOCKING)
                .state();
        assertEquals(List.of("T2", "T10"), state.transactions().stream().map(EngineState.Txn::label).toList());
        assertEquals(List.of("A2", "A10"), List.copyOf(state.values().keySet()));
        assertEquals(List.of("A2", "A10"), state.locks().stream().map(EngineState.Lock::item).toList());
    }

    @Test
    void aWrongSimulationIsRefused() {
        SimulationDef noEnd = Sim.of(Map.of("A", "0"), "R1(A)");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> new Engine(noEnd, LOCKING));
        assertEquals("T1 must end with COMMIT or ABORT.", e.getMessage());
    }

    private static Engine start(String schedule) {
        return new Engine(Sim.of(Map.of("A", "0", "B", "0"), schedule), LOCKING);
    }

    private static Engine finish(Engine engine) {
        while (!engine.isFinished()) {
            engine.step();
        }
        return engine;
    }

    private static TxnStatus status(Engine engine, String label) {
        return engine.state().transaction(label).status();
    }

    private static void steps(Engine engine, int count) {
        for (int i = 0; i < count; i++) {
            engine.step();
        }
    }

    @Test
    void oneOperationRunsPerStepInScheduleOrder() {
        Engine engine = start("R1(A) R2(B) C1 C2");
        StepResult first = engine.step();
        assertEquals(1, first.state().step());
        assertEquals("T1", first.events().getFirst().txn());
        assertEquals("T2", engine.step().events().getFirst().txn());
    }

    @Test
    void aStepTellsWhatHappened() {
        assertEquals(List.of(
                new EngineEvent(EventType.LOCK, "T1", "T1 is granted X(A)", "{}", null,
                        new EngineEvent.LockInfo("A", LockMode.X, LockAction.GRANT, null)),
                new EngineEvent(EventType.OPERATION, "T1", "T1 WRITE(A, 1)", "{}",
                        new EngineEvent.OperationInfo(1, "A", OpOutcome.EXECUTED, null, null), null)),
                start("W1(A,1) C1").step().events());
    }

    @Test
    void aFinishedRunCannotContinue() {
        Engine engine = finish(start("R1(A) C1"));
        assertEquals(2, engine.state().step());
        assertTrue(engine.state().finished());
        assertEquals(2, engine.state().transaction("T1").commitTs());
        assertThrows(IllegalStateException.class, engine::step);
    }

    @Test
    void sharedLocksAreCompatible() {
        Engine engine = start("R1(A) R2(A) C1 C2");
        steps(engine, 2);
        assertEquals(Map.of("T1", LockMode.S, "T2", LockMode.S), engine.state().lock("A").holders());
    }

    @Test
    void locksAreKeptUntilTheEnd() {
        Engine engine = start("R1(A) W1(B,1) C1");
        steps(engine, 2);
        assertEquals(Map.of("T1", LockMode.S), engine.state().lock("A").holders());
        assertEquals(Map.of("T1", LockMode.X), engine.state().lock("B").holders());
        engine.step();
        assertTrue(engine.state().locks().stream().allMatch(l -> l.holders().isEmpty()));
    }

    @Test
    void readWaitsForAnExclusiveLock() {
        Engine engine = start("W1(A,1) R2(A) C1 C2");
        steps(engine, 2);
        assertEquals(TxnStatus.BLOCKED, status(engine, "T2"));
        assertEquals(List.of("T1"), engine.state().transaction("T2").waitingFor());
        assertEquals(List.of(new EngineState.Request("T2", LockMode.S)), engine.state().lock("A").queue());
        engine.step();
        assertEquals(TxnStatus.ACTIVE, status(engine, "T2"));
    }

    @Test
    void laterReaderDoesNotOvertakeAWaitingWriter() {
        Engine engine = start("R1(A) W2(A,2) R3(A) C1 C2 C3");
        steps(engine, 4);
        assertEquals(TxnStatus.ACTIVE, status(engine, "T2"));
        assertEquals(TxnStatus.BLOCKED, status(engine, "T3"));
    }

    @Test
    void upgradeGoesToTheFrontOfTheQueue() {
        Engine engine = start("R1(A) R2(A) W3(A,3) W1(A,1) C2 C1 C3");
        steps(engine, 5);
        assertEquals(Map.of("T1", LockMode.X), engine.state().lock("A").holders());
        assertEquals(TxnStatus.BLOCKED, status(engine, "T3"));
    }

    @Test
    void abortRestoresTheOldValuesInReverseOrder() {
        Engine engine = finish(start("W1(A,1) W1(A,2) W1(B,3) A1"));
        assertEquals(Map.of("A", "0", "B", "0"), engine.state().values());
        assertEquals("user abort", engine.state().transaction("T1").abortReason());
    }

    @Test
    void dirtyReadIsNotPossible() {
        Engine engine = new Engine(Sim.of(Map.of("A", "100"), "W1(A,200) R2(A) A1 C2"), LOCKING);
        assertEquals(List.of("T2 100"), reads(engine));
        assertEquals(Map.of("A", "100"), engine.state().values());
    }

    @Test
    void nonRepeatableReadIsNotPossible() {
        Engine engine = new Engine(Sim.of(Map.of("A", "100"), "R1(A) W2(A,50) C2 R1(A) C1"), LOCKING);
        assertEquals(List.of("T1 100", "T1 100"), reads(engine));
        assertEquals(Map.of("A", "50"), engine.state().values());
        assertEquals(TxnStatus.COMMITTED, status(engine, "T2"));
    }

    /** Runs to the end and returns what was read, such as "T1 100". */
    private static List<String> reads(Engine engine) {
        List<String> reads = new ArrayList<>();
        while (!engine.isFinished()) {
            for (EngineEvent event : engine.step().events()) {
                if (event.operation() != null && event.operation().valueRead() != null) {
                    reads.add(event.txn() + " " + event.operation().valueRead());
                }
            }
        }
        return reads;
    }

    @Test
    void anEarlierStateDoesNotChange() {
        Engine engine = start("W1(A,1) C1");
        EngineState before = engine.step().state();
        engine.step();
        assertEquals(Map.of("T1", LockMode.X), before.lock("A").holders());
    }

    /** The engine may use the collections and numbers of Java, and the enums of the model. */
    @Test
    void theEngineIsPlainJava() throws IOException {
        List<String> wrong = new ArrayList<>();
        try (Stream<Path> files = Files.list(Path.of("src/main/java/edu/najah/dbsim/engine"))) {
            for (Path file : files.toList()) {
                String source = Files.readString(file);
                source.lines().filter(line -> line.startsWith("import "))
                        .map(line -> line.replace("import ", "").replace("static ", "").replace(";", "").trim())
                        .filter(name -> !isAllowed(name)).forEach(name -> wrong.add(file.getFileName() + ": " + name));
                if (source.matches("(?s).*\\b(Math\\.random|System\\.currentTimeMillis|System\\.nanoTime)\\b.*")) {
                    wrong.add(file.getFileName() + ": random numbers or a clock");
                }
            }
        }
        assertEquals(List.of(), wrong);
    }

    private static boolean isAllowed(String name) {
        if (name.startsWith("edu.najah.dbsim.model.")) {
            try {
                return Class.forName(name).isEnum();
            } catch (ClassNotFoundException e) {
                return false;
            }
        }
        boolean random = name.contains("Random") || name.equals("java.util.UUID") || name.equals("java.util.Date");
        return (name.startsWith("java.util.") || name.startsWith("java.math.")) && !random;
    }
}

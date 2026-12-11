package edu.najah.dbsim.engine;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.IsolationLevel;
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
    private static final RunSettings MVCC = new RunSettings(ConcurrencyMode.MVCC_SI,
            IsolationLevel.SNAPSHOT, DeadlockPolicy.DETECT_YOUNGEST);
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
    void mvccStartsWithOneVersionOfEachItemAndNoLocks() {
        EngineState state = new Engine(DEADLOCK, MVCC).state();
        assertEquals(List.of(), state.locks());
        assertEquals(List.of(new EngineState.Version("A", 0, "0", null, 0, 0, false),
                new EngineState.Version("B", 0, "0", null, 0, 0, false)), state.versions());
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

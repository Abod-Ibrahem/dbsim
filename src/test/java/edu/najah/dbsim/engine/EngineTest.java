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
import java.util.Random;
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

    private static Engine mvcc(String schedule) {
        return new Engine(Sim.of(Map.of("A", "0", "B", "0"), schedule), MVCC);
    }

    private static String valueRead(StepResult step) {
        return step.events().getFirst().operation().valueRead();
    }

    @Test
    void mvccReadsNeverWait() {
        Engine engine = mvcc("W1(A,1) R2(A) C1 R2(A) C2");
        engine.step();
        assertEquals("0", valueRead(engine.step()));
        engine.step();
        assertEquals("0", valueRead(engine.step()));
        assertEquals(TxnStatus.COMMITTED, status(finish(engine), "T2"));
    }

    @Test
    void mvccReadSaysWhichVersionItSaw() {
        Engine engine = mvcc("W1(A,1) C1 R2(A) C2");
        steps(engine, 2);
        assertEquals(new EngineEvent.OperationInfo(1, "A", OpOutcome.EXECUTED, "1", 1),
                engine.step().events().getFirst().operation());
    }

    @Test
    void mvccTransactionReadsItsOwnWrite() {
        Engine engine = mvcc("W1(A,1) R1(A) C1");
        engine.step();
        assertEquals("1", valueRead(engine.step()));
    }

    @Test
    void eachWriteMakesANewVersion() {
        Engine engine = mvcc("W1(A,1) W1(A,2) C1");
        steps(engine, 2);
        assertEquals(List.of(new EngineState.Version("A", 0, "0", null, 0, 0, false),
                new EngineState.Version("A", 1, "1", "T1", 1, null, false),
                new EngineState.Version("A", 2, "2", "T1", 2, null, false)),
                engine.state().versions().stream().filter(v -> v.item().equals("A")).toList());
        assertEquals("0", engine.state().values().get("A"));
        engine.step();
        assertEquals("2", engine.state().values().get("A"));
        assertEquals(3, engine.state().versions().get(2).commitTs());
    }

    @Test
    void versionsOfAnAbortedTransactionAreNeverSeen() {
        Engine engine = finish(mvcc("W1(A,1) A1 R2(A) C2"));
        assertTrue(engine.state().versions().get(1).aborted());
        assertEquals("0", engine.state().values().get("A"));
    }

    @Test
    void mvccWriterContinuesWhenTheOtherWriterAborts() {
        Engine engine = mvcc("W1(A,1) W2(A,2) A1 C2");
        steps(engine, 2);
        assertEquals(List.of("T1"), engine.state().transaction("T2").waitingFor());
        assertEquals("2", finish(engine).state().values().get("A"));
    }

    @Test
    void firstWriterWinsWhenBothChangeTheSameItem() {
        Engine engine = finish(new Engine(Sim.of(Map.of("A", "100"), "R1(A) R2(A) W1(A,70) W2(A,50) C1 C2"), MVCC));
        assertEquals("serialization failure", engine.state().transaction("T2").abortReason());
        assertEquals(TxnStatus.COMMITTED, status(engine, "T1"));
        assertEquals(Map.of("A", "70"), engine.state().values());
    }

    @Test
    void mvccSnapshotAbortsAWriteOverANewerVersion() {
        Engine engine = finish(mvcc("R1(A) W2(A,2) C2 W1(A,1) C1"));
        assertEquals("serialization failure", engine.state().transaction("T1").abortReason());
    }

    @Test
    void mvccUsesTheSameDeadlockDetection() {
        Engine engine = finish(new Engine(DEADLOCK, MVCC));
        assertEquals(List.of(new EngineState.Deadlock(List.of("T1", "T2"), "T2", 4)), engine.state().deadlocks());
        assertEquals(Map.of("A", "1", "B", "1"), engine.state().values());
    }

    private static Engine run(String items, String schedule, ConcurrencyMode mode, IsolationLevel level) {
        Map<String, String> values = new java.util.TreeMap<>();
        for (String pair : items.split(",")) {
            values.put(pair.split("=")[0], pair.split("=")[1]);
        }
        return new Engine(Sim.of(values, schedule), new RunSettings(mode, level, DeadlockPolicy.DETECT_YOUNGEST));
    }

    private static final String LOST_UPDATE = "R1(A) R2(A) W1(A,70) W2(A,50) C1 C2";
    private static final String DIRTY_READ = "W1(A,200) R2(A) A1 C2";
    private static final String NON_REPEATABLE = "R1(A) W2(A,50) C2 R1(A) C1";

    @Test
    void readCommittedReleasesTheReadLockAfterTheRead() {
        Engine engine = run("A=0", "R1(A) W2(A,1) C2 C1", ConcurrencyMode.STRICT_2PL, IsolationLevel.READ_COMMITTED);
        engine.step();
        assertTrue(engine.state().lock("A").holders().isEmpty());
        assertEquals(TxnStatus.ACTIVE, engine.step().state().transaction("T2").status());
    }

    @Test
    void readCommittedKeepsAnExclusiveLockAfterAReadOfItsOwnWrite() {
        Engine engine = run("A=0", "W1(A,1) R1(A) C1", ConcurrencyMode.STRICT_2PL, IsolationLevel.READ_COMMITTED);
        steps(engine, 2);
        assertEquals(Map.of("T1", LockMode.X), engine.state().lock("A").holders());
    }

    @Test
    void lostUpdateHappensAtReadCommitted() {
        for (ConcurrencyMode mode : List.of(ConcurrencyMode.STRICT_2PL, ConcurrencyMode.MVCC_SI)) {
            Engine engine = finish(run("A=100", LOST_UPDATE, mode, IsolationLevel.READ_COMMITTED));
            assertEquals(Map.of("A", "50"), engine.state().values(), mode.toString());
            assertTrue(engine.state().transactions().stream().allMatch(t -> t.status() == TxnStatus.COMMITTED));
        }
    }

    @Test
    void readUncommittedReadsDirtyData() {
        Engine engine = run("A=100", DIRTY_READ, ConcurrencyMode.STRICT_2PL, IsolationLevel.READ_UNCOMMITTED);
        assertEquals(List.of("T2 200"), reads(engine));
        assertEquals(Map.of("A", "100"), engine.state().values());
        assertEquals(TxnStatus.COMMITTED, status(engine, "T2"));
    }

    @Test
    void readUncommittedTakesNoReadLock() {
        Engine engine = run("A=0", "R1(A) C1", ConcurrencyMode.STRICT_2PL, IsolationLevel.READ_UNCOMMITTED);
        engine.step();
        assertTrue(engine.state().lock("A").holders().isEmpty());
    }

    @Test
    void readCommittedNeverReadsDirtyData() {
        assertEquals(List.of("T2 100"), reads(run("A=100", DIRTY_READ, ConcurrencyMode.STRICT_2PL,
                IsolationLevel.READ_COMMITTED)));
        assertEquals(List.of("T2 100"), reads(run("A=100", DIRTY_READ, ConcurrencyMode.MVCC_SI,
                IsolationLevel.READ_COMMITTED)));
    }

    @Test
    void readCommittedSeesANewValueInTheSameTransaction() {
        for (ConcurrencyMode mode : List.of(ConcurrencyMode.STRICT_2PL, ConcurrencyMode.MVCC_SI)) {
            assertEquals(List.of("T1 100", "T1 50"),
                    reads(run("A=100", NON_REPEATABLE, mode, IsolationLevel.READ_COMMITTED)), mode.toString());
        }
    }

    @Test
    void snapshotReadsTheSameValueTwice() {
        assertEquals(List.of("T1 100", "T1 100"),
                reads(run("A=100", NON_REPEATABLE, ConcurrencyMode.MVCC_SI, IsolationLevel.SNAPSHOT)));
    }

    private static Engine prevent(DeadlockPolicy policy, String schedule) {
        return new Engine(Sim.of(Map.of("A", "0", "B", "0"), schedule),
                new RunSettings(ConcurrencyMode.STRICT_2PL, IsolationLevel.SERIALIZABLE, policy));
    }

    private static final String CLASSIC = "W1(A,1) W2(B,2) W1(B,1) W2(A,2) C1 C2";

    @Test
    void waitDieLetsTheOlderWaitAndTheYoungerDie() {
        Engine engine = prevent(DeadlockPolicy.WAIT_DIE, CLASSIC);
        steps(engine, 3);
        assertEquals(TxnStatus.BLOCKED, status(engine, "T1"));
        StepResult younger = engine.step();
        assertEquals(TxnStatus.ABORTED, status(engine, "T2"));
        assertEquals(List.of(EventType.LOCK, EventType.OPERATION, EventType.ABORT, EventType.LOCK, EventType.LOCK),
                younger.events().stream().map(EngineEvent::type).toList());
        finish(engine);
        assertEquals("wait-die", engine.state().transaction("T2").abortReason());
        assertEquals(TxnStatus.COMMITTED, status(engine, "T1"));
        assertEquals(Map.of("A", "1", "B", "1"), engine.state().values());
        assertEquals(List.of(), engine.state().deadlocks());
    }

    @Test
    void woundWaitLetsTheOlderWoundTheYounger() {
        Engine engine = prevent(DeadlockPolicy.WOUND_WAIT, CLASSIC);
        steps(engine, 3);
        assertEquals("wounded", engine.state().transaction("T2").abortReason());
        assertEquals(Map.of("T1", LockMode.X), engine.state().lock("B").holders());
        finish(engine);
        assertEquals(TxnStatus.COMMITTED, status(engine, "T1"));
        assertEquals(Map.of("A", "1", "B", "1"), engine.state().values());
        assertEquals(List.of(), engine.state().deadlocks());
    }

    @Test
    void woundWaitLetsTheYoungerWait() {
        Engine engine = prevent(DeadlockPolicy.WOUND_WAIT, "W1(A,1) W2(A,2) C1 C2");
        steps(engine, 2);
        assertEquals(TxnStatus.BLOCKED, status(engine, "T2"));
        assertEquals(TxnStatus.COMMITTED, status(finish(engine), "T2"));
    }

    @Test
    void waitDieAbortsTheYoungerAtOnce() {
        Engine engine = finish(prevent(DeadlockPolicy.WAIT_DIE, "W1(A,1) W2(A,2) C1 C2"));
        assertEquals("wait-die", engine.state().transaction("T2").abortReason());
        assertEquals(Map.of("A", "1", "B", "0"), engine.state().values());
    }

    @Test
    void abortedWaiterUnblocksTheQueueBehindIt() {
        // T2 waits for X behind T1's S, and T3's S waits behind T2. Wounding T2 lets T3 share with T1.
        Engine engine = finish(prevent(DeadlockPolicy.WOUND_WAIT, "R1(A) W2(B,1) W2(A,2) R3(A) W1(B,9) C1 C2 C3"));
        assertEquals("wounded", engine.state().transaction("T2").abortReason());
        assertEquals(TxnStatus.COMMITTED, status(engine, "T3"));
    }

    @Test
    void anomalyIsReportedInTheLastStep() {
        Engine engine = run("A=100", LOST_UPDATE, ConcurrencyMode.MVCC_SI, IsolationLevel.READ_COMMITTED);
        assertNull(engine.analysis());
        StepResult last = null;
        while (!engine.isFinished()) {
            last = engine.step();
        }
        assertEquals(EventType.ANOMALY_DETECTED, last.events().getLast().type());
        assertEquals("Lost update on A: T1 -> T2 -> T1", last.events().getLast().message());
        assertFalse(engine.analysis().serializable());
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
    void classicDeadlockAbortsTheYoungestTransaction() {
        Engine engine = new Engine(DEADLOCK, LOCKING);
        steps(engine, 3);
        StepResult result = engine.step();

        assertEquals(List.of("T2 waits for X(A), blocked by T1 (queue position 1)", "T2 WRITE(A, 2) is blocked",
                "Deadlock detected: T1 -> T2 -> T1", "T2 aborted as deadlock victim (youngest)",
                "T2 releases X(B)", "T1 is granted X(B)"),
                result.events().stream().map(EngineEvent::message).toList());
        assertEquals(List.of(new EngineState.Deadlock(List.of("T1", "T2"), "T2", 4)), result.state().deadlocks());

        finish(engine);
        assertEquals("deadlock victim", engine.state().transaction("T2").abortReason());
        assertEquals(TxnStatus.COMMITTED, status(engine, "T1"));
        assertEquals(Map.of("A", "1", "B", "1"), engine.state().values());
        assertEquals(6, engine.state().step());
    }

    /** T2 has the larger number but started first, so T1 is the youngest. */
    @Test
    void theYoungestIsTheOneThatStartedLast() {
        Engine engine = finish(start("W2(A,1) W1(B,2) W2(B,1) W1(A,2) C1 C2"));
        assertEquals("deadlock victim", engine.state().transaction("T1").abortReason());
    }

    @Test
    void twoReadersThatBothWantToWriteAreADeadlock() {
        Engine engine = finish(start("R1(A) R2(A) W1(A,70) W2(A,50) C1 C2"));
        assertEquals("T2", engine.state().deadlocks().getFirst().victim());
        assertEquals("70", engine.state().values().get("A"));
    }

    @Test
    void threeWayDeadlockIsFoundAndStartsAtTheSmallestLabel() {
        Engine engine = finish(new Engine(Sim.of(Map.of("A", "0", "B", "0", "C", "0"),
                "W1(A,1) W2(B,2) W3(C,3) W1(B,1) W2(C,2) W3(A,3) C1 C2 C3"), LOCKING));
        assertEquals(List.of(new EngineState.Deadlock(List.of("T1", "T2", "T3"), "T3", 6)),
                engine.state().deadlocks());
    }

    @Test
    void waitingWithoutACycleIsNotADeadlock() {
        Engine engine = finish(start("W1(A,1) W2(A,2) C1 C2"));
        assertEquals(List.of(), engine.state().deadlocks());
        assertEquals(TxnStatus.COMMITTED, status(engine, "T2"));
    }

    @Test
    void waitEdgesRememberWhenTheyEnded() {
        Engine engine = start("W1(A,1) W2(A,2) C1 C2");
        steps(engine, 2);
        assertEquals(List.of(new EngineState.WaitEdge("T2", "T1", "A", 2, null)), engine.state().waitEdges());
        engine.step();
        assertEquals(List.of(new EngineState.WaitEdge("T2", "T1", "A", 2, 3)), engine.state().waitEdges());
    }

    /** Runs many random simulations: every one must finish, with everything released. */
    @Test
    void randomSimulationsAlwaysFinish() {
        for (int seed = 0; seed < 1500; seed++) {
            SimulationDef def = randomSimulation(new Random(seed));
            for (RunSettings settings : RunSettings.all()) {
                String name = "seed " + seed + " " + settings;
                Engine engine = new Engine(def, settings);
                int limit = 200;
                while (!engine.isFinished()) {
                    assertTrue(limit-- > 0, "does not finish: " + name);
                    engine.step();
                }
                EngineState end = engine.state();
                assertTrue(end.locks().stream().allMatch(l -> l.holders().isEmpty() && l.queue().isEmpty()), name);
                assertTrue(end.waitEdges().stream().allMatch(e -> e.resolvedStep() != null), name);
                if (settings.deadlockPolicy() != DeadlockPolicy.DETECT_YOUNGEST) {
                    assertTrue(end.deadlocks().isEmpty(), name);
                }
                if (settings.isolation() == IsolationLevel.SERIALIZABLE) {
                    assertTrue(engine.analysis().serializable(), name);
                    assertTrue(engine.analysis().anomalies().isEmpty(), name);
                }
                if (settings.isolation() != IsolationLevel.READ_UNCOMMITTED) {
                    assertEquals(Recoverability.STRICT, engine.analysis().recoverability(), name);
                }
                if (!engine.analysis().serializable()) {
                    assertFalse(engine.analysis().anomalies().isEmpty(), name);
                }
            }
        }
    }

    private static SimulationDef randomSimulation(Random random) {
        int txns = 2 + random.nextInt(3);
        List<List<String>> parts = new ArrayList<>();
        for (int t = 1; t <= txns; t++) {
            List<String> ops = new ArrayList<>();
            for (int i = 0, n = 1 + random.nextInt(4); i < n; i++) {
                String item = random.nextBoolean() ? "A" : "B";
                ops.add(random.nextBoolean() ? "R" + t + "(" + item + ")"
                        : "W" + t + "(" + item + "," + (t * 10 + i) + ")");
            }
            ops.add((random.nextInt(5) == 0 ? "A" : "C") + t);
            parts.add(ops);
        }
        List<String> schedule = new ArrayList<>();
        while (parts.stream().anyMatch(p -> !p.isEmpty())) {
            List<String> part = parts.get(random.nextInt(parts.size()));
            if (!part.isEmpty()) {
                schedule.add(part.removeFirst());
            }
        }
        return Sim.of(Map.of("A", "0", "B", "0"), String.join(" ", schedule));
    }

    @Test
    void replayGivesTheSameState() {
        Engine engine = new Engine(DEADLOCK, LOCKING);
        steps(engine, 4);
        assertEquals(engine.state(), Engine.replay(DEADLOCK, LOCKING, 4).state());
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

package edu.najah.dbsim.engine;

import static edu.najah.dbsim.model.ConcurrencyMode.*;
import static edu.najah.dbsim.model.DeadlockPolicy.*;
import static edu.najah.dbsim.model.IsolationLevel.*;
import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.IsolationLevel;
import edu.najah.dbsim.model.TxnStatus;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The expected results of 04-engine.md section 10, for the features in the plan. */
class GoldenScenarioTest {

    private static final String LOST_UPDATE = "R1(A) R2(A) W1(A,70) W2(A,50) C1 C2";
    private static final String DIRTY_READ = "W1(A,200) R2(A) A1 C2";
    private static final String NON_REPEATABLE = "R1(A) W2(A,50) C2 R1(A) C1";
    private static final String DEADLOCK = "W1(A,1) W2(B,2) W1(B,1) W2(A,2) C1 C2";
    private static final String WRITE_SKEW = "R1(A) R1(B) R2(A) R2(B) W1(A,0) W2(B,0) C1 C2";

    static Arguments row(String schedule, String items, ConcurrencyMode mode, IsolationLevel level,
            DeadlockPolicy policy, String finalValues, String outcome, boolean serializable, String anomalies,
            int deadlocks, String recoverability) {
        return Arguments.of(schedule, items, mode, level, policy, finalValues, outcome, serializable, anomalies,
                deadlocks, recoverability);
    }

    static List<Arguments> scenarios() {
        return List.of(
                row(LOST_UPDATE, "A=100", STRICT_2PL, SERIALIZABLE, DETECT_YOUNGEST, "A=70", "T1 ok, T2 deadlock victim", true, "", 1, "STRICT"),
                row(LOST_UPDATE, "A=100", STRICT_2PL, READ_COMMITTED, DETECT_YOUNGEST, "A=50", "T1 ok, T2 ok", false, "Lost update", 0, "STRICT"),
                row(LOST_UPDATE, "A=100", MVCC_SI, READ_COMMITTED, DETECT_YOUNGEST, "A=50", "T1 ok, T2 ok", false, "Lost update", 0, "STRICT"),
                row(LOST_UPDATE, "A=100", MVCC_SI, SNAPSHOT, DETECT_YOUNGEST, "A=70", "T1 ok, T2 serialization failure", true, "", 0, "STRICT"),

                row(DIRTY_READ, "A=100", STRICT_2PL, READ_UNCOMMITTED, DETECT_YOUNGEST, "A=100", "T1 user abort, T2 ok", true, "Dirty read", 0, "NON_RECOVERABLE"),
                row(DIRTY_READ, "A=100", STRICT_2PL, READ_COMMITTED, DETECT_YOUNGEST, "A=100", "T1 user abort, T2 ok", true, "", 0, "STRICT"),
                row(DIRTY_READ, "A=100", STRICT_2PL, SERIALIZABLE, DETECT_YOUNGEST, "A=100", "T1 user abort, T2 ok", true, "", 0, "STRICT"),
                row(DIRTY_READ, "A=100", MVCC_SI, READ_COMMITTED, DETECT_YOUNGEST, "A=100", "T1 user abort, T2 ok", true, "", 0, "STRICT"),

                row(NON_REPEATABLE, "A=100", STRICT_2PL, READ_COMMITTED, DETECT_YOUNGEST, "A=50", "T1 ok, T2 ok", false, "Non-repeatable read", 0, "STRICT"),
                row(NON_REPEATABLE, "A=100", STRICT_2PL, SERIALIZABLE, DETECT_YOUNGEST, "A=50", "T1 ok, T2 ok", true, "", 0, "STRICT"),
                row(NON_REPEATABLE, "A=100", MVCC_SI, READ_COMMITTED, DETECT_YOUNGEST, "A=50", "T1 ok, T2 ok", false, "Non-repeatable read", 0, "STRICT"),
                row(NON_REPEATABLE, "A=100", MVCC_SI, SNAPSHOT, DETECT_YOUNGEST, "A=50", "T1 ok, T2 ok", true, "", 0, "STRICT"),

                row(WRITE_SKEW, "A=1,B=1", MVCC_SI, SNAPSHOT, DETECT_YOUNGEST, "A=0,B=0", "T1 ok, T2 ok", false, "Write skew", 0, "STRICT"),
                row(WRITE_SKEW, "A=1,B=1", STRICT_2PL, SERIALIZABLE, DETECT_YOUNGEST, "A=0,B=1", "T1 ok, T2 deadlock victim", true, "", 1, "STRICT"),

                row(DEADLOCK, "A=0,B=0", STRICT_2PL, SERIALIZABLE, DETECT_YOUNGEST, "A=1,B=1", "T1 ok, T2 deadlock victim", true, "", 1, "STRICT"),
                row(DEADLOCK, "A=0,B=0", STRICT_2PL, SERIALIZABLE, WAIT_DIE, "A=1,B=1", "T1 ok, T2 wait-die", true, "", 0, "STRICT"),
                row(DEADLOCK, "A=0,B=0", STRICT_2PL, SERIALIZABLE, WOUND_WAIT, "A=1,B=1", "T1 ok, T2 wounded", true, "", 0, "STRICT"),
                row(DEADLOCK, "A=0,B=0", MVCC_SI, SNAPSHOT, DETECT_YOUNGEST, "A=1,B=1", "T1 ok, T2 deadlock victim", true, "", 1, "STRICT"),
                row(DEADLOCK, "A=0,B=0", MVCC_SI, READ_COMMITTED, DETECT_YOUNGEST, "A=1,B=1", "T1 ok, T2 deadlock victim", true, "", 1, "STRICT"));
    }

    @ParameterizedTest(name = "{0} {2} {3} {4}")
    @MethodSource("scenarios")
    void givesTheExpectedResult(String schedule, String items, ConcurrencyMode mode, IsolationLevel level,
            DeadlockPolicy policy, String finalValues, String outcome, boolean serializable, String anomalies,
            int deadlocks, String recoverability) {
        Engine engine = Sim.finish(Sim.of(parse(items), schedule), new RunSettings(mode, level, policy));
        EngineState state = engine.state();

        assertEquals(parse(finalValues), state.values());
        assertEquals(outcome, state.transactions().stream()
                .map(t -> t.label() + " " + (t.status() == TxnStatus.COMMITTED ? "ok" : t.abortReason()))
                .collect(Collectors.joining(", ")));
        assertEquals(serializable, engine.analysis().serializable());
        assertEquals(anomalies, engine.analysis().anomalies().stream()
                .map(Anomaly::name).collect(Collectors.joining(", ")));
        assertEquals(deadlocks, state.deadlocks().size());
        assertEquals(recoverability, engine.analysis().recoverability().name());
    }

    private static Map<String, String> parse(String text) {
        Map<String, String> values = new java.util.TreeMap<>();
        for (String pair : text.split(",")) {
            values.put(pair.split("=")[0], pair.split("=")[1]);
        }
        return values;
    }
}

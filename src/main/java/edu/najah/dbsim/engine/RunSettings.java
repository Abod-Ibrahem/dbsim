package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.IsolationLevel;
import java.util.ArrayList;
import java.util.List;

/** How a simulation is run. Only the combinations that the engine can already do are possible. */
public record RunSettings(ConcurrencyMode mode, IsolationLevel isolation, DeadlockPolicy deadlockPolicy) {

    public RunSettings {
        if (!isolationLevels(mode).contains(isolation) || !policies(mode).contains(deadlockPolicy)) {
            throw new IllegalArgumentException(
                    mode + " with " + isolation + " and " + deadlockPolicy + " is not supported");
        }
    }

    public static List<ConcurrencyMode> modes() {
        return List.of(ConcurrencyMode.STRICT_2PL, ConcurrencyMode.MVCC_SI);
    }

    public static List<IsolationLevel> isolationLevels(ConcurrencyMode mode) {
        return switch (mode) {
            case STRICT_2PL -> List.of(IsolationLevel.SERIALIZABLE, IsolationLevel.READ_COMMITTED,
                    IsolationLevel.READ_UNCOMMITTED);
            case MVCC_SI -> List.of(IsolationLevel.SNAPSHOT, IsolationLevel.READ_COMMITTED);
            default -> List.of();
        };
    }

    public static List<DeadlockPolicy> policies(ConcurrencyMode mode) {
        return switch (mode) {
            case STRICT_2PL -> List.of(DeadlockPolicy.DETECT_YOUNGEST, DeadlockPolicy.WAIT_DIE,
                    DeadlockPolicy.WOUND_WAIT);
            case MVCC_SI -> List.of(DeadlockPolicy.DETECT_YOUNGEST);
            default -> List.of();
        };
    }

    public static List<RunSettings> all() {
        List<RunSettings> all = new ArrayList<>();
        for (ConcurrencyMode mode : modes()) {
            for (IsolationLevel level : isolationLevels(mode)) {
                for (DeadlockPolicy policy : policies(mode)) {
                    all.add(new RunSettings(mode, level, policy));
                }
            }
        }
        return all;
    }
}

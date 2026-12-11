package edu.najah.dbsim.engine;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.IsolationLevel;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RunSettingsTest {

    /** Only what the engine can already do is offered. */
    @Test
    void lockingAndMvccAreOffered() {
        assertEquals(List.of(ConcurrencyMode.STRICT_2PL, ConcurrencyMode.MVCC_SI), RunSettings.modes());
        assertEquals(List.of(DeadlockPolicy.DETECT_YOUNGEST, DeadlockPolicy.WAIT_DIE, DeadlockPolicy.WOUND_WAIT),
                RunSettings.policies(ConcurrencyMode.STRICT_2PL));
        assertEquals(List.of(DeadlockPolicy.DETECT_YOUNGEST), RunSettings.policies(ConcurrencyMode.MVCC_SI));
    }

    @Test
    void lockingOffersThreeLevelsAndMvccTwo() {
        assertEquals(List.of(IsolationLevel.SERIALIZABLE, IsolationLevel.READ_COMMITTED,
                IsolationLevel.READ_UNCOMMITTED), RunSettings.isolationLevels(ConcurrencyMode.STRICT_2PL));
        assertEquals(List.of(IsolationLevel.SNAPSHOT, IsolationLevel.READ_COMMITTED),
                RunSettings.isolationLevels(ConcurrencyMode.MVCC_SI));
    }

    @Test
    void everyOfferedCombinationIsAccepted() {
        assertEquals(11, RunSettings.all().size());
    }

    @ParameterizedTest
    @CsvSource({
            "STRICT_2PL, SNAPSHOT, DETECT_YOUNGEST",
            "STRICT_2PL, REPEATABLE_READ, DETECT_YOUNGEST",
            "STRICT_2PL, SERIALIZABLE, TIMEOUT",
            "MVCC_SI, SERIALIZABLE, DETECT_YOUNGEST",
            "MVCC_SI, SNAPSHOT, WAIT_DIE",
            "BASIC_2PL, SERIALIZABLE, DETECT_YOUNGEST",
            "MVCC_SSI, SERIALIZABLE, DETECT_YOUNGEST"})
    void otherCombinationsAreRefused(ConcurrencyMode mode, IsolationLevel isolation, DeadlockPolicy policy) {
        assertThrows(IllegalArgumentException.class, () -> new RunSettings(mode, isolation, policy));
    }
}

package edu.najah.dbsim.ui;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.engine.EngineState;
import org.junit.jupiter.api.Test;

/** How a version is described on the run screen. */
class RunControllerTest {

    @Test
    void theStartingValueIsCommitted() {
        assertEquals("committed", RunController.versionStatus(new EngineState.Version("A", 0, "100", null, 0, 0, false)));
    }

    @Test
    void aNewVersionIsNotCommittedUntilItsWriterCommits() {
        assertEquals("not committed", RunController.versionStatus(
                new EngineState.Version("A", 1, "70", "T1", 3, null, false)));
        assertEquals("committed in step 5", RunController.versionStatus(
                new EngineState.Version("A", 1, "70", "T1", 3, 5, false)));
    }

    @Test
    void aVersionOfAnAbortedTransactionSaysSo() {
        assertEquals("aborted", RunController.versionStatus(new EngineState.Version("A", 2, "50", "T2", 4, null, true)));
    }

    @Test
    void theStartingValueHasNoWriter() {
        assertEquals("start", RunController.writer(new EngineState.Version("A", 0, "100", null, 0, 0, false)));
        assertEquals("T1", RunController.writer(new EngineState.Version("A", 1, "70", "T1", 3, null, false)));
    }
}

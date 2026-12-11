package edu.najah.dbsim.ui;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.ExecutionStatus;
import edu.najah.dbsim.model.IsolationLevel;
import edu.najah.dbsim.service.RunRow;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The lines of the compare screen, with the numbers of sample runs 1 and 2 of "Lost update". */
class CompareControllerTest {

    private static final RunRow STRICT = new RunRow(1, 1, "Lost update", "Omar Saleh", ConcurrencyMode.STRICT_2PL,
            IsolationLevel.SERIALIZABLE, DeadlockPolicy.DETECT_YOUNGEST, ExecutionStatus.COMPLETED, 6, true, null,
            2, 1, 1, 2, 1, 0, new BigDecimal("0.1667"));
    private static final RunRow MVCC = new RunRow(2, 1, "Lost update", "Omar Saleh", ConcurrencyMode.MVCC_SI,
            IsolationLevel.READ_COMMITTED, DeadlockPolicy.DETECT_YOUNGEST, ExecutionStatus.COMPLETED, 7, false, null,
            2, 2, 0, 0, 0, 1, new BigDecimal("0.2857"));

    @Test
    void everyNumberIsShownForBothRuns() {
        List<CompareController.Line> lines = CompareController.lines(STRICT, MVCC);
        assertEquals(List.of("Mode", "Isolation level", "Deadlocks handled by", "Status", "Steps", "Commits", "Aborts",
                "Lock waits", "Deadlocks", "Anomalies", "Serializable", "Commits per step"),
                lines.stream().map(CompareController.Line::name).toList());
        assertEquals(new CompareController.Line("Mode", "Strict 2PL", "MVCC"), lines.get(0));
        assertEquals(new CompareController.Line("Anomalies", "0", "1"), lines.get(9));
        assertEquals(new CompareController.Line("Serializable", "Yes", "No"), lines.get(10));
    }

    @Test
    void onlyLinesThatDifferAreMarked() {
        List<CompareController.Line> lines = CompareController.lines(STRICT, MVCC);
        assertFalse(lines.get(2).differs());
        assertTrue(lines.get(4).differs());
    }

    @Test
    void theOlderRunComesFirst() {
        assertEquals(List.of(STRICT, MVCC), CompareController.inOrder(MVCC, STRICT));
    }
}

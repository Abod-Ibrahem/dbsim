package edu.najah.dbsim.ui;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.engine.EngineState;
import edu.najah.dbsim.model.TxnStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What the drawing shows. The drawing itself is checked by looking at it. */
class GraphCanvasTest {

    private static EngineState state(List<EngineState.WaitEdge> edges, List<EngineState.Deadlock> deadlocks) {
        return new EngineState(4, false,
                List.of(new EngineState.Txn("T1", TxnStatus.ACTIVE, 1, null, null, 2, List.of()),
                        new EngineState.Txn("T2", TxnStatus.ABORTED, 2, null, "deadlock victim", 2, List.of())),
                Map.of(), List.of(), List.of(), edges, deadlocks);
    }

    /** Step 4 of "Classic deadlock": both waits ended when T2 was aborted. */
    private static final EngineState CLASSIC = state(
            List.of(new EngineState.WaitEdge("T1", "T2", "B", 3, 4), new EngineState.WaitEdge("T2", "T1", "A", 4, 4)),
            List.of(new EngineState.Deadlock(List.of("T1", "T2"), "T2", 4)));

    @Test
    void theCycleStaysVisibleAfterItWasBroken() {
        assertEquals(List.of(new GraphCanvas.Arrow("T1", "T2", "B", true), new GraphCanvas.Arrow("T2", "T1", "A", true)),
                GraphCanvas.arrows(CLASSIC));
    }

    @Test
    void theCaptionNamesTheCycleAndTheAbortedTransaction() {
        assertEquals("Deadlock in step 4: T1 → T2 → T1. T2 was aborted.",
                GraphCanvas.caption(CLASSIC, GraphCanvas.arrows(CLASSIC)));
    }

    @Test
    void waitsThatEndedWithoutADeadlockAreNotShown() {
        EngineState state = state(List.of(new EngineState.WaitEdge("T2", "T1", "A", 2, 3),
                new EngineState.WaitEdge("T1", "T2", "B", 3, null)), List.of());
        List<GraphCanvas.Arrow> arrows = GraphCanvas.arrows(state);
        assertEquals(List.of(new GraphCanvas.Arrow("T1", "T2", "B", false)), arrows);
        assertEquals("An arrow means \"waits for\".", GraphCanvas.caption(state, arrows));
    }

    @Test
    void nothingToShowAtTheStart() {
        EngineState state = state(List.of(), List.of());
        assertEquals("No transaction is waiting.", GraphCanvas.caption(state, GraphCanvas.arrows(state)));
    }

    @Test
    void theAbortedTransactionIsMarkedWithTextAsWellAsColour() {
        assertEquals("✕ aborted", GraphCanvas.status(CLASSIC.transaction("T2")));
        assertEquals("active", GraphCanvas.status(CLASSIC.transaction("T1")));
    }
}

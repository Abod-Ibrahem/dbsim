package edu.najah.dbsim.engine;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.OpType;
import edu.najah.dbsim.model.Phenomenon;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Hand-made histories, because the engine never produces some of them. */
class AnalyzerTest {

    private static Action read(int step, String txn, String item, int version, String writer) {
        return new Action(step, txn, OpType.READ, item, version, writer);
    }

    private static Action write(int step, String txn, String item, int version) {
        return new Action(step, txn, OpType.WRITE, item, version, txn);
    }

    private static Action end(int step, String txn, OpType type) {
        return new Action(step, txn, type, null, 0, null);
    }

    private static Recoverability recoverability(Action... actions) {
        return Analyzer.analyze(List.of(actions)).recoverability();
    }

    @Test
    void readingUncommittedDataAndCommittingFirstIsNonRecoverable() {
        assertEquals(Recoverability.NON_RECOVERABLE, recoverability(write(1, "T1", "A", 1),
                read(2, "T2", "A", 1, "T1"), end(3, "T2", OpType.COMMIT), end(4, "T1", OpType.COMMIT)));
    }

    @Test
    void readingUncommittedDataAndCommittingLaterIsRecoverable() {
        assertEquals(Recoverability.RECOVERABLE, recoverability(write(1, "T1", "A", 1),
                read(2, "T2", "A", 1, "T1"), end(3, "T1", OpType.COMMIT), end(4, "T2", OpType.COMMIT)));
    }

    @Test
    void overwritingUncommittedDataIsCascadelessButNotStrict() {
        assertEquals(Recoverability.CASCADELESS, recoverability(write(1, "T1", "A", 1),
                write(2, "T2", "A", 2), end(3, "T1", OpType.COMMIT), end(4, "T2", OpType.COMMIT)));
    }

    @Test
    void readingCommittedDataIsStrict() {
        assertEquals(Recoverability.STRICT, recoverability(write(1, "T1", "A", 1),
                end(2, "T1", OpType.COMMIT), read(3, "T2", "A", 1, "T1"), end(4, "T2", OpType.COMMIT)));
    }

    @Test
    void readingDataOfATransactionThatAbortedAndCommittingFirstIsNonRecoverable() {
        assertEquals(Recoverability.NON_RECOVERABLE, recoverability(write(1, "T1", "A", 1),
                read(2, "T2", "A", 1, "T1"), end(3, "T2", OpType.COMMIT), end(4, "T1", OpType.ABORT)));
    }

    @Test
    void readingDataOfATransactionThatAbortedIsADirtyRead() {
        Analysis analysis = Analyzer.analyze(List.of(write(1, "T1", "A", 1), read(2, "T2", "A", 1, "T1"),
                end(3, "T1", OpType.ABORT), end(4, "T2", OpType.COMMIT)));
        assertTrue(analysis.serializable());
        assertEquals(List.of(Phenomenon.G1A), analysis.anomalies().stream().map(Anomaly::phenomenon).toList());
    }

    @Test
    void conflictsOfAbortedTransactionsDoNotCount() {
        Analysis analysis = Analyzer.analyze(List.of(read(1, "T1", "A", 0, null), write(2, "T2", "A", 1),
                write(3, "T1", "A", 2), end(4, "T1", OpType.COMMIT), end(5, "T2", OpType.ABORT)));
        assertTrue(analysis.serializable());
        assertEquals(List.of(), analysis.conflicts());
        assertEquals(List.of("T1"), analysis.serialOrder());
    }

    @Test
    void writingInTurnOnTwoItemsIsADirtyWrite() {
        Analysis analysis = Analyzer.analyze(List.of(write(1, "T1", "A", 1), write(2, "T2", "A", 2),
                write(3, "T2", "B", 3), write(4, "T1", "B", 4), end(5, "T1", OpType.COMMIT),
                end(6, "T2", OpType.COMMIT)));
        assertFalse(analysis.serializable());
        assertEquals(List.of(), analysis.serialOrder());
        assertEquals(List.of(Phenomenon.G0), analysis.anomalies().stream().map(Anomaly::phenomenon).toList());
    }

    @Test
    void readingAValueThatIsOverwrittenLaterIsAnIntermediateRead() {
        Analysis analysis = Analyzer.analyze(List.of(write(1, "T1", "A", 1), read(2, "T2", "A", 1, "T1"),
                write(3, "T1", "A", 2), end(4, "T1", OpType.COMMIT), end(5, "T2", OpType.COMMIT)));
        assertFalse(analysis.serializable());
        assertEquals(Phenomenon.G1B, analysis.anomalies().getFirst().phenomenon());
    }

    @Test
    void mutualDirtyReadsAreCircularInformationFlow() {
        Analysis analysis = Analyzer.analyze(List.of(write(1, "T1", "A", 1), write(2, "T2", "B", 2),
                read(3, "T1", "B", 2, "T2"), read(4, "T2", "A", 1, "T1"),
                end(5, "T1", OpType.COMMIT), end(6, "T2", OpType.COMMIT)));
        assertEquals(List.of(Phenomenon.G1C), analysis.anomalies().stream().map(Anomaly::phenomenon).toList());
    }

    @Test
    void readingTwoItemsFromDifferentMomentsIsReadSkew() {
        Analysis analysis = Analyzer.analyze(List.of(read(1, "T1", "A", 0, null), write(2, "T2", "A", 1),
                write(3, "T2", "B", 2), end(4, "T2", OpType.COMMIT), read(5, "T1", "B", 2, "T2"),
                end(6, "T1", OpType.COMMIT)));
        assertEquals(List.of("Read skew"), analysis.anomalies().stream().map(Anomaly::name).toList());
    }

    @Test
    void serialOrderFollowsTheConflicts() {
        Analysis analysis = Analyzer.analyze(List.of(read(1, "T1", "A", 0, null), write(2, "T2", "A", 1),
                end(3, "T2", OpType.COMMIT), write(4, "T3", "B", 2), end(5, "T3", OpType.COMMIT),
                read(6, "T1", "B", 0, null), end(7, "T1", OpType.COMMIT)));
        assertTrue(analysis.serializable());
        assertEquals(List.of("T1", "T2", "T3"), analysis.serialOrder());
    }

    @Test
    void everyTransactionInAnAnomalyHasARole() {
        Analysis analysis = Analyzer.analyze(List.of(write(1, "T1", "A", 1), read(2, "T2", "A", 1, "T1"),
                end(3, "T1", OpType.ABORT), end(4, "T2", OpType.COMMIT)));
        assertEquals(java.util.Map.of("T1", "WRITER", "T2", "READER"), analysis.anomalies().getFirst().members());
    }
}

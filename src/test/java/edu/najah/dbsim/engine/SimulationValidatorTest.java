package edu.najah.dbsim.engine;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.OpType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SimulationValidatorTest {

    private static void assertProblem(SimulationDef def, String text) {
        List<String> problems = SimulationValidator.check(def);
        assertTrue(problems.stream().anyMatch(p -> p.contains(text)), problems.toString());
    }

    private static SimulationDef sim(String schedule) {
        return Sim.of(Map.of("A", "0"), schedule);
    }

    @Test
    void correctSimulationHasNoProblems() {
        assertEquals(List.of(), SimulationValidator.check(sim("R1(A) W2(A,1) C1 A2")));
    }

    @Test
    void everyTransactionMustEndWithCommitOrAbort() {
        assertProblem(sim("R1(A)"), "T1 must end with COMMIT or ABORT");
    }

    @Test
    void nothingMayFollowCommit() {
        assertProblem(sim("C1 R1(A) C1"), "only as its last operation");
    }

    @Test
    void writeNeedsAValue() {
        assertProblem(sim("W1(A) C1"), "needs a value");
    }

    @Test
    void itemMustExist() {
        assertProblem(sim("R1(Z) C1"), "Z does not exist");
    }

    @Test
    void scheduleMustKeepTheOrderOfEachTransaction() {
        SimulationDef good = sim("R1(A) C1");
        assertProblem(new SimulationDef(good.items(), good.transactions(),
                List.of(new OpRef("T1", 2), new OpRef("T1", 1))), "order of T1");
    }

    @Test
    void scheduleMustContainEveryOperationOnce() {
        SimulationDef good = sim("R1(A) C1");
        assertProblem(new SimulationDef(good.items(), good.transactions(), List.of(new OpRef("T1", 1))),
                "every operation");
    }

    @Test
    void namesMustBeUniqueAndWellFormed() {
        List<TxnDef> txns = List.of(new TxnDef("T1", List.of(new OpDef(1, OpType.COMMIT, null, null))));
        List<OpRef> order = List.of(new OpRef("T1", 1));
        assertProblem(new SimulationDef(List.of(new ItemDef("A", "1"), new ItemDef("A", "2")), txns, order), "twice");
        assertProblem(new SimulationDef(List.of(new ItemDef("9x", "1")), txns, order), "must start with a letter");
    }

    @Test
    void unsupportedOperationsAreRejected() {
        assertProblem(new SimulationDef(List.of(new ItemDef("A", "1")),
                List.of(new TxnDef("T1", List.of(new OpDef(1, OpType.DELETE, "A", null), new OpDef(2, OpType.COMMIT, null, null)))),
                List.of(new OpRef("T1", 1), new OpRef("T1", 2))), "DELETE is not supported");
    }

    @Test
    void itemsAndTransactionsAreRequired() {
        assertProblem(new SimulationDef(List.of(), List.of(), List.of()), "at least one item");
        assertProblem(new SimulationDef(List.of(), List.of(), List.of()), "at least one transaction");
    }
}

package edu.najah.dbsim.ui;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.engine.ItemDef;
import edu.najah.dbsim.engine.OpDef;
import edu.najah.dbsim.engine.OpRef;
import edu.najah.dbsim.engine.SimulationDef;
import edu.najah.dbsim.engine.SimulationValidator;
import edu.najah.dbsim.model.OpType;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class EditorModelTest {

    private static final List<ItemDef> ITEMS = List.of(new ItemDef("A", "1"));

    @Test
    void operationsAreNumberedInScheduleOrder() {
        SimulationDef def = EditorModel.definition(ITEMS, List.of("T1", "T2"), List.of(
                new EditorModel.Step("T2", OpType.COMMIT, null, null),
                new EditorModel.Step("T1", OpType.READ, "A", null),
                new EditorModel.Step("T1", OpType.COMMIT, null, null)));
        assertEquals(List.of(new OpRef("T2", 1), new OpRef("T1", 1), new OpRef("T1", 2)), def.schedule());
        assertEquals(new OpDef(1, OpType.READ, "A", null), def.transactions().getFirst().operations().getFirst());
        assertEquals(List.of(), SimulationValidator.check(def));
    }

    @Test
    void transactionWithoutOperationsIsKeptSoThatItIsReported() {
        SimulationDef def = EditorModel.definition(ITEMS, List.of("T1"), List.of());
        assertEquals(List.of("T1 must end with COMMIT or ABORT."), SimulationValidator.check(def));
    }

    @Test
    void definitionSurvivesBeingOpenedAndSaved() {
        SimulationDef def = EditorModel.definition(ITEMS, List.of("T1", "T2"), List.of(
                new EditorModel.Step("T2", OpType.WRITE, "A", "5"),
                new EditorModel.Step("T1", OpType.ABORT, null, null),
                new EditorModel.Step("T2", OpType.COMMIT, null, null)));
        assertEquals(def, EditorModel.definition(ITEMS, List.of("T1", "T2"), EditorModel.steps(def)));
    }

    @Test
    void nextLabelIsNotUsedYet() {
        assertEquals("T1", EditorModel.nextLabel("T", List.of()));
        assertEquals("T3", EditorModel.nextLabel("T", List.of("T1", "T2", "T4")));
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '\'', value = {"70, 70", "-1.5, -1.5", "true, true", "null, null", "'\"x\"', '\"x\"'",
            "hello, '\"hello\"'", "'{\"a\": 1}', '{\"a\": 1}'", "007, '\"007\"'"})
    void valueBecomesJson(String typed, String json) {
        assertEquals(json, EditorModel.json(typed));
    }

    @Test
    void quotesInATextAreEscaped() {
        assertEquals("\"say \\\"hi\\\" \\\\\"", EditorModel.json("say \"hi\" \\"));
    }
}

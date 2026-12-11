package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.engine.Engine;
import edu.najah.dbsim.engine.ItemDef;
import edu.najah.dbsim.engine.OpDef;
import edu.najah.dbsim.engine.OpRef;
import edu.najah.dbsim.engine.RunSettings;
import edu.najah.dbsim.engine.SimulationDef;
import edu.najah.dbsim.engine.TxnDef;
import edu.najah.dbsim.model.OpType;
import edu.najah.dbsim.model.Simulation;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Simulations go from the database into the engine. */
class SimulationMapperTest extends ServiceTest {

    private SimulationDef load(int simulationId) {
        try (EntityManager em = jpa.createEntityManager()) {
            return SimulationMapper.toDefinition(em.find(Simulation.class, simulationId));
        }
    }

    @Test
    void classicDeadlockIsConvertedCompletely() {
        SimulationDef def = load(6);
        assertEquals(List.of(new ItemDef("A", "0"), new ItemDef("B", "0")), def.items());
        assertEquals(List.of(
                new TxnDef("T1", List.of(new OpDef(1, OpType.WRITE, "A", "1"), new OpDef(2, OpType.WRITE, "B", "1"),
                        new OpDef(3, OpType.COMMIT, null, null))),
                new TxnDef("T2", List.of(new OpDef(1, OpType.WRITE, "B", "2"), new OpDef(2, OpType.WRITE, "A", "2"),
                        new OpDef(3, OpType.COMMIT, null, null)))), def.transactions());
        assertEquals(List.of(new OpRef("T1", 1), new OpRef("T2", 1), new OpRef("T1", 2), new OpRef("T2", 2),
                new OpRef("T1", 3), new OpRef("T2", 3)), def.schedule());
    }

    @Test
    void aSimulationFromTheDatabaseStartsWithEverySetting() {
        SimulationDef def = load(6);
        for (RunSettings settings : RunSettings.all()) {
            assertEquals(0, new Engine(def, settings).state().step(), settings.toString());
        }
    }
}

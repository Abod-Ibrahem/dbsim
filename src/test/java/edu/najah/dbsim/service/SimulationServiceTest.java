package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.engine.ItemDef;
import edu.najah.dbsim.engine.OpDef;
import edu.najah.dbsim.engine.OpRef;
import edu.najah.dbsim.engine.RunSettings;
import edu.najah.dbsim.engine.SimulationDef;
import edu.najah.dbsim.engine.TxnDef;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.IsolationLevel;
import edu.najah.dbsim.model.OpType;
import edu.najah.dbsim.model.SimTransaction;
import edu.najah.dbsim.model.Simulation;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SimulationServiceTest extends ServiceTest {

    private static final int LOST_UPDATE = 1;

    private static SimulationDraft draft(Integer id, String name, boolean isPublic) {
        return draft(id, name, isPublic, lostUpdate());
    }

    private static SimulationDraft draft(Integer id, String name, boolean isPublic, SimulationDef definition) {
        return new SimulationDraft(id, name, "A test", isPublic, definition, Map.of("T1", "Withdraw 30"), false);
    }

    private static SimulationDef lostUpdate() {
        return new SimulationDef(List.of(new ItemDef("A", "100")), List.of(
                new TxnDef("T1", List.of(new OpDef(1, OpType.READ, "A", null), new OpDef(2, OpType.WRITE, "A", "70"),
                        new OpDef(3, OpType.COMMIT, null, null))),
                new TxnDef("T2", List.of(new OpDef(1, OpType.READ, "A", null), new OpDef(2, OpType.WRITE, "A", "50"),
                        new OpDef(3, OpType.COMMIT, null, null)))),
                List.of(new OpRef("T1", 1), new OpRef("T2", 1), new OpRef("T1", 2), new OpRef("T2", 2),
                        new OpRef("T1", 3), new OpRef("T2", 3)));
    }

    private static SimulationDef changed(String value) {
        return new SimulationDef(List.of(new ItemDef("A", value), new ItemDef("B", "\"text\"")),
                lostUpdate().transactions(), List.of(new OpRef("T2", 1), new OpRef("T1", 1), new OpRef("T1", 2),
                        new OpRef("T2", 2), new OpRef("T1", 3), new OpRef("T2", 3)));
    }

    private void addRun(AppUser user, int simulation) throws Exception {
        try (Connection connection = database.connect(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    WITH run AS (
                        INSERT INTO execution (simulation_id, started_by, concurrency_mode, isolation_level,
                                               engine_version, status, started_at)
                        VALUES (%d, %d, 'STRICT_2PL', 'SERIALIZABLE', 'test', 'RUNNING', now())
                        RETURNING execution_id)
                    INSERT INTO execution_event (execution_id, step_no, seq_in_step, event_type, message)
                    SELECT execution_id, 1, 1, 'STATUS_CHANGE', 'test' FROM run""".formatted(simulation,
                    user.getUserId()));
        }
    }

    private int countAnomalies() throws Exception {
        try (Connection connection = database.connect(); Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("SELECT count(*) FROM anomaly")) {
            row.next();
            return row.getInt(1);
        }
    }

    private List<String> namesOf(AppUser user) {
        return simulations.mine(user).stream().map(SimulationRow::name).toList();
    }

    private static String parts(Simulation simulation) {
        String items = simulation.getItems().stream().map(i -> i.getItemKey() + "=" + i.getInitialValue())
                .collect(Collectors.joining(" "));
        String operations = simulation.getTransactions().stream().map(SimTransaction::getOperations)
                .flatMap(List::stream)
                .map(o -> o.getSchedulePosition() + ":" + o.getTransaction().getLabel() + "." + o.getSeqInTxn()
                        + " " + o.getOpType() + " " + (o.getItem() == null ? "" : o.getItem().getItemKey())
                        + " " + o.getWriteValue() + " " + o.getPredicate())
                .collect(Collectors.joining(", "));
        return items + " | " + operations;
    }

    @Test
    void newSimulationCanBeSavedAndLoaded() {
        AppUser user = newStudent();
        int id = simulations.save(user, draft(null, " Mine ", false));
        SimulationDraft loaded = simulations.load(user, id);
        assertEquals("Mine", loaded.name());
        assertEquals("A test", loaded.description());
        assertEquals(lostUpdate(), loaded.definition());

        SimulationRow row = simulations.mine(user).getFirst();
        assertEquals("Mine", row.name());
        assertEquals(2, row.transactions());
        assertEquals(0, row.runs());
        assertFalse(row.isPublic());
    }

    @Test
    void savingAgainReplacesTheItemsAndTheSchedule() {
        AppUser user = newStudent();
        int id = simulations.save(user, draft(null, "Mine", false));
        simulations.save(user, draft(id, "Mine", false, changed("5")));
        SimulationDraft loaded = simulations.load(user, id);
        assertEquals(changed("5"), loaded.definition());
        assertEquals("Withdraw 30", loaded.descriptions().get("T1"));
    }

    @Test
    void changingOnlyTheScheduleUpdatesTheDateOfTheLastChange() {
        AppUser user = newStudent();
        int id = simulations.save(user, draft(null, "Mine", false));
        OffsetDateTime before = simulations.mine(user).getFirst().updatedAt();
        simulations.save(user, draft(id, "Mine", false, changed("5")));
        OffsetDateTime after = simulations.mine(user).getFirst().updatedAt();
        assertTrue(after.isAfter(before), before + " -> " + after);
    }

    @Test
    void wrongScheduleCannotBeSaved() {
        AppUser user = newStudent();
        SimulationDef wrong = new SimulationDef(lostUpdate().items(), lostUpdate().transactions(),
                lostUpdate().schedule().reversed());
        UserException e = assertThrows(UserException.class,
                () -> simulations.save(user, draft(null, "Mine", false, wrong)));
        assertTrue(e.getMessage().contains("order of T1"), e.getMessage());
        assertTrue(simulations.mine(user).isEmpty());
    }

    @Test
    void whenTheDatabaseRejectsASaveNothingChanges() {
        AppUser user = newStudent();
        int id = simulations.save(user, draft(null, "Mine", false));
        UserException e = assertThrows(UserException.class,
                () -> simulations.save(user, draft(id, "Renamed", false, changed("{broken"))));
        assertTrue(e.getMessage().contains("JSON"), e.getMessage());
        assertEquals("Mine", simulations.load(user, id).name());
        assertEquals(lostUpdate(), simulations.load(user, id).definition());
    }

    @Test
    void messageOfATriggerIsShownToTheUser() {
        AppUser user = newStudent();
        int id = simulations.save(user, draft(null, "Mine", false));
        UserException e = assertThrows(UserException.class, () -> jpa.inTransaction(em -> {
            Simulation simulation = em.find(Simulation.class, id);
            simulation.getTransactions().getFirst().getOperations().getFirst().setSchedulePosition(2);
            return null;
        }));
        assertTrue(e.getMessage().contains("Schedule position 2 is already used"), e.getMessage());
    }

    @Test
    void simulationWithRunsIsReadOnlyButCanBeCopied() throws Exception {
        AppUser user = newStudent();
        int id = simulations.save(user, draft(null, "Mine", false));
        assertFalse(simulations.load(user, id).readOnly());
        addRun(user, id);
        assertTrue(simulations.load(user, id).readOnly());
        UserException e = assertThrows(UserException.class,
                () -> simulations.save(user, draft(id, "Mine", false, changed("5"))));
        assertTrue(e.getMessage().contains("already has runs"), e.getMessage());
        assertFalse(simulations.load(user, simulations.copy(user, id)).readOnly());
    }

    @Test
    void nameAndDescriptionCanBeChanged() {
        AppUser user = newStudent();
        int id = simulations.save(user, draft(null, "Mine", false));
        assertEquals(id, simulations.save(user, draft(id, "Renamed", false)));
        assertEquals(List.of("Renamed"), namesOf(user));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void nameIsNeeded(String name) {
        AppUser user = newStudent();
        assertThrows(UserException.class, () -> simulations.save(user, draft(null, name, false)));
    }

    @Test
    void nameCanBeUsedOnlyOncePerUser() {
        AppUser user = newStudent();
        simulations.save(user, draft(null, "Mine", false));
        UserException e = assertThrows(UserException.class, () -> simulations.save(user, draft(null, "Mine", false)));
        assertEquals("You already have a simulation with this name.", e.getMessage());
    }

    @Test
    void studentCanCopyLostUpdateButNotChangeIt() {
        AppUser user = newStudent();
        assertTrue(simulations.templates().stream().anyMatch(t -> t.name().equals("Lost update")));
        int copy = simulations.copy(user, LOST_UPDATE);
        SimulationDraft loaded = simulations.load(user, copy);
        assertEquals("Lost update", loaded.name());
        assertFalse(loaded.isPublic());
        assertFalse(loaded.readOnly());

        assertTrue(simulations.load(user, LOST_UPDATE).readOnly());
        assertThrows(UserException.class, () -> simulations.save(user, draft(LOST_UPDATE, "Changed", false)));
        assertThrows(UserException.class, () -> simulations.delete(user, LOST_UPDATE));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6})
    void copyOfATemplateHasTheSameParts(int template) {
        AppUser user = newStudent();
        int copy = simulations.copy(user, template);
        try (EntityManager em = jpa.createEntityManager()) {
            Simulation original = em.find(Simulation.class, template);
            Simulation copied = em.find(Simulation.class, copy);
            assertEquals(parts(original), parts(copied));
            assertEquals(template, copied.getParent().getSimulationId());
            assertEquals(user.getUserId(), copied.getOwner().getUserId());
        }
    }

    @Test
    void eachCopyGetsItsOwnName() {
        AppUser user = newStudent();
        for (int i = 0; i < 3; i++) {
            simulations.copy(user, LOST_UPDATE);
        }
        assertEquals(List.of("Lost update", "Lost update (copy 2)", "Lost update (copy)"),
                namesOf(user).stream().sorted().toList());
    }

    @Test
    void studentCannotReachAnotherStudentsPrivateSimulation() {
        AppUser owner = newStudent();
        AppUser other = newStudent();
        int id = simulations.save(owner, draft(null, "Private", false));
        assertThrows(UserException.class, () -> simulations.load(other, id));
        assertThrows(UserException.class, () -> simulations.copy(other, id));
        assertThrows(UserException.class, () -> simulations.save(other, draft(id, "Changed", false)));
        assertThrows(UserException.class, () -> simulations.delete(other, id));
        assertTrue(namesOf(other).isEmpty());
        assertTrue(simulations.templates().stream().noneMatch(t -> t.id() == id));
        assertEquals(List.of("Private"), namesOf(owner));
    }

    @Test
    void adminCanOpenEverySimulation() {
        int id = simulations.save(newStudent(), draft(null, "Private", false));
        assertEquals("Private", simulations.load(sampleUser("admin@dbsim.ps"), id).name());
    }

    @Test
    void onlyInstructorsAndAdminsCanMakeASimulationPublic() {
        AppUser student = newStudent();
        assertThrows(UserException.class, () -> simulations.save(student, draft(null, "Mine", true)));
        int id = simulations.save(student, draft(null, "Mine", false));
        assertThrows(UserException.class, () -> simulations.save(student, draft(id, "Mine", true)));

        for (String email : List.of("rana.haddad@dbsim.ps", "admin@dbsim.ps")) {
            AppUser user = sampleUser(email);
            int template = simulations.save(user, draft(null, "Test " + System.nanoTime(), true));
            try {
                assertTrue(simulations.templates().stream().anyMatch(t -> t.id() == template));
            } finally {
                simulations.delete(user, template);
            }
        }
    }

    @Test
    void ownerCanDeleteASimulationWithItsRuns() throws Exception {
        AppUser user = newStudent();
        int id = simulations.copy(user, LOST_UPDATE);
        addRun(user, id);
        assertEquals(1, simulations.mine(user).getFirst().runs());
        simulations.delete(user, id);
        assertTrue(simulations.mine(user).isEmpty());
    }

    @Test
    void deletingASimulationDeletesOnlyItsOwnAnomalies() throws Exception {
        int before = countAnomalies();
        AppUser user = newStudent();
        int id = simulations.copy(user, LOST_UPDATE);
        RunSession run = runs.start(user, id, new RunSettings(ConcurrencyMode.MVCC_SI, IsolationLevel.READ_COMMITTED,
                DeadlockPolicy.DETECT_YOUNGEST));
        while (!run.isFinished()) {
            run.step();
        }
        assertEquals(before + 1, countAnomalies());
        simulations.delete(user, id);
        assertEquals(before, countAnomalies());
    }
}

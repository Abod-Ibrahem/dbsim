package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.SimTransaction;
import edu.najah.dbsim.model.Simulation;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SimulationServiceTest extends ServiceTest {

    private static final int LOST_UPDATE = 1;

    private static SimulationDraft draft(Integer id, String name, boolean isPublic) {
        return new SimulationDraft(id, name, "A test", isPublic, false);
    }

    private List<String> namesOf(AppUser user) {
        return simulations.mine(user).stream().map(SimulationRow::name).toList();
    }

    /** All parts of a simulation in one line, to compare two of them. */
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
        assertEquals(draft(id, "Mine", false), simulations.load(user, id));

        SimulationRow row = simulations.mine(user).getFirst();
        assertEquals("Mine", row.name());
        assertEquals(2, row.transactions());
        assertEquals(0, row.runs());
        assertFalse(row.isPublic());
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
        try (Connection connection = database.connect(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    WITH run AS (
                        INSERT INTO execution (simulation_id, started_by, concurrency_mode, isolation_level,
                                               engine_version, status, started_at)
                        VALUES (%d, %d, 'STRICT_2PL', 'SERIALIZABLE', 'test', 'RUNNING', now())
                        RETURNING execution_id)
                    INSERT INTO execution_event (execution_id, step_no, seq_in_step, event_type, message)
                    SELECT execution_id, 1, 1, 'STATUS_CHANGE', 'test' FROM run""".formatted(id, user.getUserId()));
        }
        assertEquals(1, simulations.mine(user).getFirst().runs());
        simulations.delete(user, id);
        assertTrue(simulations.mine(user).isEmpty());
    }
}

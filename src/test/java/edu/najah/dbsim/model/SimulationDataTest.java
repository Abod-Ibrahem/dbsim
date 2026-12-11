package edu.najah.dbsim.model;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.db.TestDatabase;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Loads and saves users and simulations. Other rows may exist, so it finds the sample rows by id. */
class SimulationDataTest {

    private Jpa jpa;
    private EntityManager em;

    @BeforeEach
    void open() {
        jpa = new Jpa(TestDatabase.config());
        em = jpa.createEntityManager();
    }

    @AfterEach
    void close() {
        if (em != null) em.close();
        if (jpa != null) jpa.close();
    }

    @ParameterizedTest
    @CsvSource({
            "1, admin@dbsim.ps, ADMIN",
            "2, rana.haddad@dbsim.ps, INSTRUCTOR",
            "3, omar.saleh@stu.dbsim.ps, STUDENT",
            "4, lina.odeh@stu.dbsim.ps, STUDENT",
            "5, yousef.nasser@stu.dbsim.ps, STUDENT",
            "6, huda.khalil@stu.dbsim.ps, STUDENT"})
    void sampleUsersLoad(int id, String email, UserRole role) {
        AppUser user = em.find(AppUser.class, id);
        assertEquals(email, user.getEmail());
        assertEquals(role, user.getRole());
        assertNotNull(user.getCreatedAt());
    }

    @Test
    void sampleSimulationsLoadWithAllTheirParts() {
        int items = 0, transactions = 0, operations = 0;
        for (int id = 1; id <= 8; id++) {
            Simulation simulation = em.find(Simulation.class, id);
            items += simulation.getItems().size();
            transactions += simulation.getTransactions().size();
            for (SimTransaction transaction : simulation.getTransactions()) {
                operations += transaction.getOperations().size();
            }
        }
        assertEquals(14, items);
        assertEquals(17, transactions);
        assertEquals(47, operations);
    }

    @Test
    void lostUpdateIsLoadedCorrectly() {
        Simulation lostUpdate = em.find(Simulation.class, 1);
        assertEquals("Rana Haddad", lostUpdate.getOwner().getFullName());
        assertTrue(lostUpdate.isPublic());
        assertNull(lostUpdate.getParent());
        assertEquals("100", lostUpdate.getItems().getFirst().getInitialValue());

        Operation write = lostUpdate.getTransactions().getFirst().getOperations().get(1);
        assertEquals(OpType.WRITE, write.getOpType());
        assertEquals("A", write.getItem().getItemKey());
        assertEquals("70", write.getWriteValue());
        assertEquals(3, write.getSchedulePosition());

        assertEquals(6, em.find(Simulation.class, 7).getParent().getSimulationId());
    }

    @Test
    void scanPredicateAndMissingRowLoad() {
        Simulation phantom = em.createQuery(
                "select s from Simulation s where s.name = 'Phantom read' and s.owner.userId = 2",
                Simulation.class).getSingleResult();
        DataItem missing = phantom.getItems().getLast();
        assertEquals("D3", missing.getItemKey());
        assertEquals("null", missing.getInitialValue());

        Operation scan = phantom.getTransactions().getFirst().getOperations().getFirst();
        assertEquals(OpType.SCAN, scan.getOpType());
        assertNull(scan.getItem());
        assertNull(scan.getWriteValue());
        assertTrue(scan.getPredicate().contains("on_call"), scan.getPredicate());
    }

    /** Rolls back at the end, so it leaves nothing in the database. */
    @Test
    void simulationIsSavedWithAllItsParts() {
        em.getTransaction().begin();
        Simulation simulation = new Simulation();
        simulation.setOwner(em.find(AppUser.class, 3));
        simulation.setName("JPA test");
        DataItem a = simulation.addItem("A", "{\"x\": 1}");
        simulation.addItem("B", "null");
        SimTransaction t1 = simulation.addTransaction("T1", null);
        t1.addOperation(OpType.WRITE, a, "5", 1);
        t1.addOperation(OpType.COMMIT, null, null, 2);
        em.persist(simulation);
        em.flush();
        em.clear();

        Simulation loaded = em.find(Simulation.class, simulation.getSimulationId());
        assertEquals("{\"x\": 1}", loaded.getItems().getFirst().getInitialValue());
        assertEquals("null", loaded.getItems().getLast().getInitialValue());
        Operation write = loaded.getTransactions().getFirst().getOperations().getFirst();
        assertEquals("5", write.getWriteValue());
        assertNull(write.getPredicate());
        assertEquals(OpType.COMMIT, loaded.getTransactions().getFirst().getOperations().getLast().getOpType());
        em.getTransaction().rollback();
    }

    /** Rolls back at the end, so it leaves nothing in the database. */
    @Test
    void userIsSaved() {
        em.getTransaction().begin();
        AppUser user = new AppUser();
        user.setFullName("JPA Test");
        user.setEmail("jpa.test@stu.dbsim.ps");
        user.setPasswordHash("not a real hash");
        user.setRole(UserRole.STUDENT);
        em.persist(user);
        em.flush();
        em.clear();

        AppUser loaded = em.find(AppUser.class, user.getUserId());
        assertEquals("jpa.test@stu.dbsim.ps", loaded.getEmail());
        assertEquals(UserRole.STUDENT, loaded.getRole());
        em.getTransaction().rollback();
    }
}

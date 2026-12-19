package edu.najah.dbsim.service;

import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.engine.SimulationValidator;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.DataItem;
import edu.najah.dbsim.model.Operation;
import edu.najah.dbsim.model.SimTransaction;
import edu.najah.dbsim.model.Simulation;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Simulations: lists, loading, saving, copying and deleting. Uses JPA. */
public class SimulationService {

    private static final int MAX_NAME = 120;

    private final Jpa jpa;

    public SimulationService(Jpa jpa) {
        this.jpa = jpa;
    }

    /** All public simulations. */
    public List<SimulationRow> templates() {
        try (EntityManager em = jpa.createEntityManager()) {
            return em.createQuery(list("s.isPublic = true"), SimulationRow.class).getResultList();
        }
    }

    public List<SimulationRow> mine(AppUser user) {
        try (EntityManager em = jpa.createEntityManager()) {
            return em.createQuery(list("s.owner.userId = :user"), SimulationRow.class)
                    .setParameter("user", user.getUserId()).getResultList();
        }
    }

    /** Shared with the administrator's all-simulations table. */
    static String list(String condition) {
        return """
                SELECT new edu.najah.dbsim.service.SimulationRow(
                    s.simulationId, s.name, s.description, s.owner.fullName, s.isPublic,
                    (SELECT count(t) FROM SimTransaction t WHERE t.simulation = s),
                    (SELECT count(e) FROM Execution e WHERE e.simulation = s),
                    s.updatedAt)
                FROM Simulation s WHERE %s ORDER BY s.name""".formatted(condition);
    }

    public boolean mayPublish(AppUser user) {
        return Access.mayPublish(user);
    }

    public SimulationDraft load(AppUser user, int id) {
        try (EntityManager em = jpa.createEntityManager()) {
            Simulation simulation = Access.visible(em, user, id);
            Map<String, String> descriptions = new HashMap<>();
            simulation.getTransactions().forEach(t -> descriptions.put(t.getLabel(), t.getDescription()));
            return new SimulationDraft(id, simulation.getName(), simulation.getDescription(), simulation.isPublic(),
                    SimulationMapper.toDefinition(simulation), descriptions,
                    !Access.mayEdit(user, simulation) || hasRuns(em, id));
        }
    }

    /** Saves everything in one database transaction and returns the id. */
    public int save(AppUser user, SimulationDraft draft) {
        check(user, draft);
        return jpa.inTransaction(em -> {
            Simulation simulation;
            if (draft.id() == null) {
                simulation = new Simulation();
                simulation.setOwner(em.getReference(AppUser.class, user.getUserId()));
            } else {
                simulation = Access.editable(em, user, draft.id());
                if (hasRuns(em, draft.id())) {
                    throw new UserException("This simulation already has runs. Duplicate it to change it.");
                }
                // Delete the old parts first, because the new ones may use the same names and positions.
                simulation.getTransactions().clear();
                em.flush();
                simulation.getItems().clear();
                em.flush();
            }
            simulation.setName(draft.name().trim());
            simulation.setDescription(draft.description());
            simulation.setPublic(draft.isPublic());
            SimulationMapper.fill(simulation, draft.definition(), draft.descriptions());
            em.persist(simulation);
            touch(em, simulation.getSimulationId());
            return simulation.getSimulationId();
        });
    }

    /** Updates the row even if only its items or schedule changed, so that the trigger sets updated_at. */
    private static void touch(EntityManager em, int id) {
        em.createQuery("UPDATE Simulation s SET s.name = s.name WHERE s.simulationId = :id")
                .setParameter("id", id).executeUpdate();
    }

    private static void check(AppUser user, SimulationDraft draft) {
        if (draft.name() == null || draft.name().isBlank() || draft.name().trim().length() > MAX_NAME) {
            throw new UserException("Write a name with at most " + MAX_NAME + " characters.");
        }
        if (draft.isPublic() && !Access.mayPublish(user)) {
            throw new UserException("Only instructors and admins can make a simulation public.");
        }
        List<String> problems = SimulationValidator.check(draft.definition());
        if (!problems.isEmpty()) {
            throw new UserException(String.join("\n", problems));
        }
    }

    /** Makes a private copy that belongs to the user, and returns its id. */
    public int copy(AppUser user, int id) {
        return jpa.inTransaction(em -> {
            Simulation original = Access.visible(em, user, id);
            Simulation copy = new Simulation();
            copy.setOwner(em.getReference(AppUser.class, user.getUserId()));
            copy.setParent(original);
            copy.setName(freeName(em, user, original.getName()));
            copy.setDescription(original.getDescription());
            Map<DataItem, DataItem> items = new HashMap<>();
            original.getItems().forEach(i -> items.put(i, copy.addItem(i.getItemKey(), i.getInitialValue())));
            for (SimTransaction t : original.getTransactions()) {
                SimTransaction newTransaction = copy.addTransaction(t.getLabel(), t.getDescription());
                for (Operation o : t.getOperations()) {
                    newTransaction.addOperation(o.getOpType(), items.get(o.getItem()), o.getWriteValue(),
                            o.getSchedulePosition()).setPredicate(o.getPredicate());
                }
            }
            em.persist(copy);
            return copy.getSimulationId();
        });
    }

    private static String freeName(EntityManager em, AppUser user, String name) {
        List<String> used = em.createQuery("SELECT s.name FROM Simulation s WHERE s.owner.userId = :user", String.class)
                .setParameter("user", user.getUserId()).getResultList();
        String free = name;
        for (int i = 1; used.contains(free); i++) {
            String suffix = i == 1 ? " (copy)" : " (copy " + i + ")";
            free = name.substring(0, Math.min(name.length(), MAX_NAME - suffix.length())) + suffix;
        }
        return free;
    }

    public void delete(AppUser user, int id) {
        jpa.inTransaction(em -> {
            Access.editable(em, user, id);
            // The database deletes the parts and the runs (ON DELETE CASCADE).
            return em.createQuery("DELETE FROM Simulation s WHERE s.simulationId = :id")
                    .setParameter("id", id).executeUpdate();
        });
    }

    private static boolean hasRuns(EntityManager em, int id) {
        return em.createQuery("SELECT count(e) FROM Execution e WHERE e.simulation.simulationId = :id", Long.class)
                .setParameter("id", id).getSingleResult() > 0;
    }
}

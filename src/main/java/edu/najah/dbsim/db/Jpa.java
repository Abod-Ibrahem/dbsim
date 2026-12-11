package edu.najah.dbsim.db;

import edu.najah.dbsim.service.Errors;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import java.util.Map;
import java.util.function.Function;

/** Gives out EntityManagers. The caller closes each one, best with try-with-resources. */
public class Jpa implements AutoCloseable {

    private final EntityManagerFactory factory;

    public Jpa(DbConfig config) {
        factory = Persistence.createEntityManagerFactory("dbsim", Map.of(
                "jakarta.persistence.jdbc.url", config.url(),
                "jakarta.persistence.jdbc.user", config.user(),
                "jakarta.persistence.jdbc.password", config.password()));
    }

    public EntityManager createEntityManager() {
        return factory.createEntityManager();
    }

    /** Runs the work in one transaction: commits if it succeeds, and rolls back if it fails. */
    public <T> T inTransaction(Function<EntityManager, T> work) {
        try (EntityManager em = createEntityManager()) {
            em.getTransaction().begin();
            try {
                T result = work.apply(em);
                em.getTransaction().commit();
                return result;
            } catch (RuntimeException e) {
                if (em.getTransaction().isActive()) {
                    em.getTransaction().rollback();
                }
                throw Errors.wrap(e);
            }
        }
    }

    @Override
    public void close() {
        factory.close();
    }
}

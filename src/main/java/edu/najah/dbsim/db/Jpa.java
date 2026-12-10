package edu.najah.dbsim.db;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import java.util.Map;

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

    @Override
    public void close() {
        factory.close();
    }
}

package edu.najah.dbsim.service;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.engine.Engine;
import edu.najah.dbsim.engine.RunSettings;
import edu.najah.dbsim.engine.SimulationDef;
import edu.najah.dbsim.engine.SimulationValidator;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.Execution;
import edu.najah.dbsim.model.ExecutionStatus;
import edu.najah.dbsim.model.Simulation;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Starts and continues runs. */
public class RunService {

    private static final String NOT_AVAILABLE = "not available";

    /** Work in one JDBC transaction. */
    private interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    private final Jpa jpa;
    private final Database database;

    public RunService(Jpa jpa, Database database) {
        this.jpa = jpa;
        this.database = database;
    }

    public RunSession start(AppUser user, int simulationId, RunSettings settings) {
        try (EntityManager em = jpa.createEntityManager()) {
            Simulation simulation = Access.visible(em, user, simulationId);
            SimulationDef definition = definition(simulation);
            SimulationMapper.Ids ids = SimulationMapper.ids(simulation);
            int runId = inTransaction(connection -> RunWriter.createRun(connection, simulationId, user.getUserId(),
                    settings, ids));
            return new RunSession(runId, simulation.getName(), definition, settings, ids, database, 0);
        }
    }

    /** Opens an unfinished run where it stopped. */
    public RunSession resume(AppUser user, int runId) {
        try (EntityManager em = jpa.createEntityManager()) {
            Execution run = em.find(Execution.class, runId);
            if (run == null || !run.getStartedBy().getUserId().equals(user.getUserId())) {
                throw new UserException("Only the person who started this run can continue it.");
            }
            if (run.getFinishedAt() != null) {
                throw new UserException("This run is already finished.");
            }
            RunSettings settings = settings(run);
            SimulationDef definition = definition(run.getSimulation());
            SimulationMapper.Ids ids = SimulationMapper.ids(run.getSimulation());
            RunSession session = new RunSession(runId, run.getSimulation().getName(), definition, settings, ids,
                    database, run.getCurrentStep());
            if (run.getStatus() == ExecutionStatus.CREATED) {
                inTransaction(connection -> {
                    new RunWriter(connection, runId, ids).startCreatedRun();
                    return null;
                });
            }
            return session;
        }
    }

    /** The recoverability of a finished run. It is not in the database, so the run is repeated to find it. */
    public String recoverability(AppUser user, int runId) {
        new RunQueries(database).details(user, runId);
        try (EntityManager em = jpa.createEntityManager()) {
            Execution run = em.find(Execution.class, runId);
            if (run.getStatus() != ExecutionStatus.COMPLETED) {
                return NOT_AVAILABLE;
            }
            Engine engine = Engine.replay(definition(run.getSimulation()), settings(run), run.getCurrentStep());
            return engine.isFinished() ? engine.analysis().recoverability().toString() : NOT_AVAILABLE;
        } catch (UserException | IllegalStateException e) {
            // The run uses features that this app does not support, such as SCAN.
            return NOT_AVAILABLE;
        }
    }

    private static SimulationDef definition(Simulation simulation) {
        SimulationDef definition = SimulationMapper.toDefinition(simulation);
        List<String> problems = SimulationValidator.check(definition);
        if (!problems.isEmpty()) {
            throw new UserException("This simulation can be viewed but not run:\n" + String.join("\n", problems));
        }
        return definition;
    }

    private static RunSettings settings(Execution run) {
        if (run.isRestartAborted()) {
            throw new UserException("This run restarts aborted transactions, so it can be viewed but not continued.");
        }
        try {
            return new RunSettings(run.getConcurrencyMode(), run.getIsolationLevel(), run.getDeadlockPolicy());
        } catch (IllegalArgumentException e) {
            throw new UserException("This run uses settings that are not supported, so it can only be viewed.", e);
        }
    }

    private <T> T inTransaction(Work<T> work) {
        try (Connection connection = database.connect()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw Errors.wrap(e);
        }
    }
}

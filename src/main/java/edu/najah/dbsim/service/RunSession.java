package edu.najah.dbsim.service;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.engine.Analysis;
import edu.najah.dbsim.engine.Engine;
import edu.najah.dbsim.engine.EngineState;
import edu.najah.dbsim.engine.RunSettings;
import edu.najah.dbsim.engine.SimulationDef;
import edu.najah.dbsim.engine.StepResult;
import java.sql.Connection;
import java.sql.SQLException;

/** A run that is going on: every step runs in the engine and is saved in the database. */
public class RunSession {

    private final int runId;
    private final String simulationName;
    private final SimulationDef definition;
    private final RunSettings settings;
    private final SimulationMapper.Ids ids;
    private final Database database;
    private Engine engine;

    RunSession(int runId, String simulationName, SimulationDef definition, RunSettings settings,
               SimulationMapper.Ids ids, Database database, int stepsDone) {
        this.runId = runId;
        this.simulationName = simulationName;
        this.definition = definition;
        this.settings = settings;
        this.ids = ids;
        this.database = database;
        engine = Engine.replay(definition, settings, stepsDone);
    }

    /** Runs one step and saves it. If saving fails, the engine goes back, so that it can be tried again. */
    public synchronized StepResult step() {
        int before = engine.state().step();
        StepResult result = engine.step();
        try (Connection connection = database.connect()) {
            connection.setAutoCommit(false);
            try {
                new RunWriter(connection, runId, ids).saveStep(result, engine.analysis());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException | RuntimeException e) {
            engine = Engine.replay(definition, settings, before);
            throw Errors.wrap(e);
        }
        return result;
    }

    public int runId() {
        return runId;
    }

    public String simulationName() {
        return simulationName;
    }

    public SimulationDef definition() {
        return definition;
    }

    public RunSettings settings() {
        return settings;
    }

    public synchronized EngineState state() {
        return engine.state();
    }

    public synchronized boolean isFinished() {
        return engine.isFinished();
    }

    /** The result of the finished run, or null before that. */
    public synchronized Analysis analysis() {
        return engine.analysis();
    }
}

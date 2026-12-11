package edu.najah.dbsim.engine;

import java.util.List;

/** The state after a step, and what happened in it. */
public record StepResult(EngineState state, List<EngineEvent> events) {

    public StepResult {
        events = List.copyOf(events);
    }
}

package edu.najah.dbsim.engine;

import java.util.List;

public record StepResult(EngineState state, List<EngineEvent> events) {

    public StepResult {
        events = List.copyOf(events);
    }
}

package edu.najah.dbsim.service;

import edu.najah.dbsim.engine.SimulationDef;
import java.util.Map;

public record SimulationDraft(Integer id, String name, String description, boolean isPublic,
                              SimulationDef definition, Map<String, String> descriptions, boolean readOnly) {
}

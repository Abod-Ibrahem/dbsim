package edu.najah.dbsim.service;

import edu.najah.dbsim.engine.SimulationDef;
import java.util.Map;

/**
 * A simulation in the editor. The id is null for a new one.
 *
 * @param descriptions the description of each transaction, by label
 * @param readOnly     true if this user cannot save it
 */
public record SimulationDraft(Integer id, String name, String description, boolean isPublic,
                              SimulationDef definition, Map<String, String> descriptions, boolean readOnly) {
}

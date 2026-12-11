package edu.najah.dbsim.service;

/**
 * A simulation in the editor. The id is null for a new one.
 *
 * @param readOnly true if this user cannot save it
 */
public record SimulationDraft(Integer id, String name, String description, boolean isPublic, boolean readOnly) {
}

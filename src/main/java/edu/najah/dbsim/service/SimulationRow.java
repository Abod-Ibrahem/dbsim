package edu.najah.dbsim.service;

import java.time.OffsetDateTime;

/** One row in the lists of simulations. */
public record SimulationRow(Integer id, String name, String description, String owner, boolean isPublic,
                            long transactions, long runs, OffsetDateTime updatedAt) {
}

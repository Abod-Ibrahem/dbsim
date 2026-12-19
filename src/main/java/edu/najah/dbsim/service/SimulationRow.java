package edu.najah.dbsim.service;

import java.time.OffsetDateTime;

public record SimulationRow(Integer id, String name, String description, String owner, boolean isPublic,
                            long transactions, long runs, OffsetDateTime updatedAt) {
}

package edu.najah.dbsim.service;

import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.ExecutionStatus;
import edu.najah.dbsim.model.IsolationLevel;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record RunRow(int id, int simulationId, String simulation, String startedBy, ConcurrencyMode mode,
                     IsolationLevel isolation, DeadlockPolicy policy, ExecutionStatus status, int steps,
                     Boolean serializable, OffsetDateTime startedAt, int transactions, int commits, int aborts,
                     int waits, int deadlocks, int anomalies, BigDecimal throughput) {

    public String serializableText() {
        return serializable == null ? "-" : serializable ? "Yes" : "No";
    }
}

package edu.najah.dbsim.service;

import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.TxnStatus;
import java.util.List;

/** Everything about one saved run. */
public record RunDetails(RunRow run, List<Txn> transactions, List<Event> events, List<Deadlock> deadlocks,
                         List<AnomalyRow> anomalies) {

    public record Txn(String label, TxnStatus status, int startTs, Integer commitTs, String abortReason) {
    }

    public record Event(int step, int seq, String txn, EventType type, String message) {
    }

    public record Deadlock(int step, String cycle, String victim) {
    }

    public record AnomalyRow(String phenomenon, String description, String members) {
    }
}

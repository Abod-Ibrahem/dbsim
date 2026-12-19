package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.LockAction;
import edu.najah.dbsim.model.LockMode;
import edu.najah.dbsim.model.OpOutcome;

public record EngineEvent(EventType type, String txn, String message, String details,
                          OperationInfo operation, LockInfo lock) {

    public record OperationInfo(int seq, String item, OpOutcome outcome, String valueRead, Integer versionRead) {
    }

    public record LockInfo(String item, LockMode mode, LockAction action, Integer queuePosition) {
    }

    static EngineEvent simple(EventType type, String txn, String message, String details) {
        return new EngineEvent(type, txn, message, details, null, null);
    }
}

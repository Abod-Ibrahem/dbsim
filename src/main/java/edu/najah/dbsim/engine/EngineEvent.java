package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.LockAction;
import edu.najah.dbsim.model.LockMode;
import edu.najah.dbsim.model.OpOutcome;

/**
 * Something that happened in a step. The transaction is null for events of the whole system.
 * The details are JSON text. Only OPERATION events have the operation part, and only LOCK events have
 * the lock part.
 */
public record EngineEvent(EventType type, String txn, String message, String details,
                          OperationInfo operation, LockInfo lock) {

    /** versionRead is the number of the version that was read (MVCC), or null. */
    public record OperationInfo(int seq, String item, OpOutcome outcome, String valueRead, Integer versionRead) {
    }

    /** queuePosition is null unless the action is WAIT. */
    public record LockInfo(String item, LockMode mode, LockAction action, Integer queuePosition) {
    }

    static EngineEvent simple(EventType type, String txn, String message, String details) {
        return new EngineEvent(type, txn, message, details, null, null);
    }
}

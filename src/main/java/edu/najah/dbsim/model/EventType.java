package edu.najah.dbsim.model;

/** The same labels as the PostgreSQL enum event_type. */
public enum EventType {
    OPERATION, LOCK, COMMIT, ABORT, DEADLOCK_DETECTED, VICTIM_ABORTED, ANOMALY_DETECTED, STATUS_CHANGE
}

package edu.najah.dbsim.model;

/** The same labels as the PostgreSQL enum execution_status. */
public enum ExecutionStatus {
    CREATED, RUNNING, PAUSED, BLOCKED, DEADLOCKED, COMPLETED, FAILED
}

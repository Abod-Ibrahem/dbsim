package edu.najah.dbsim.model;

/** The same labels as the PostgreSQL enum op_type. */
public enum OpType {
    READ, WRITE, SCAN, INSERT, DELETE, COMMIT, ABORT, LOCK_S, LOCK_X, UNLOCK
}

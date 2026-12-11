package edu.najah.dbsim.model;

/** The same labels as the PostgreSQL enum isolation_level. */
public enum IsolationLevel {
    READ_UNCOMMITTED, READ_COMMITTED, REPEATABLE_READ, SNAPSHOT, SERIALIZABLE
}

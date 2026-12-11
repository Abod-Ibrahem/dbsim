package edu.najah.dbsim.model;

/** The same labels as the PostgreSQL enum deadlock_policy. */
public enum DeadlockPolicy {
    DETECT_YOUNGEST, DETECT_FEWEST_LOCKS, WAIT_DIE, WOUND_WAIT, TIMEOUT
}

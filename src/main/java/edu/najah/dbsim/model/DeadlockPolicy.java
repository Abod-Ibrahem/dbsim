package edu.najah.dbsim.model;

public enum DeadlockPolicy {
    DETECT_YOUNGEST, DETECT_FEWEST_LOCKS, WAIT_DIE, WOUND_WAIT, TIMEOUT
}

package edu.najah.dbsim.model;

/** The same labels as the PostgreSQL enum lock_action. */
public enum LockAction {
    REQUEST, GRANT, WAIT, UPGRADE, RELEASE
}

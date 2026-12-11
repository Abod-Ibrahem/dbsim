package edu.najah.dbsim.model;

/** The same labels as the PostgreSQL enum txn_status. */
public enum TxnStatus {
    ACTIVE, BLOCKED, COMMITTED, ABORTED
}

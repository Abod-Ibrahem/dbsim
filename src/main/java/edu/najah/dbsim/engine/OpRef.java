package edu.najah.dbsim.engine;

/** Points to one operation: the transaction, and the number of the operation in it (from 1). */
public record OpRef(String txn, int seq) {
}

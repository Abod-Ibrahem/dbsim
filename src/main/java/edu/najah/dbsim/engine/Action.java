package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.OpType;

/**
 * Something a transaction really did, for the analysis at the end.
 *
 * @param version for READ and WRITE: the number of the write that made the value (0 = starting value)
 * @param writer  for READ and WRITE: the transaction that made the value (null = starting value)
 */
record Action(int step, String txn, OpType type, String item, int version, String writer) {
}

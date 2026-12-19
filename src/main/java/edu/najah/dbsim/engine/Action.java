package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.OpType;

record Action(int step, String txn, OpType type, String item, int version, String writer) {
}

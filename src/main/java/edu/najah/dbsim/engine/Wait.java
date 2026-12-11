package edu.najah.dbsim.engine;

/** A transaction that waits for another one because of an item. */
record Wait(String waiter, String holder, String item) {
}

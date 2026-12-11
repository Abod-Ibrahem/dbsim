package edu.najah.dbsim.engine;

import java.util.List;

/** A transaction and its operations, in order. */
public record TxnDef(String label, List<OpDef> operations) {

    public TxnDef {
        operations = List.copyOf(operations);
    }
}

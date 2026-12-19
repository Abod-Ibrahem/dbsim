package edu.najah.dbsim.engine;

import java.util.List;

public record TxnDef(String label, List<OpDef> operations) {

    public TxnDef {
        operations = List.copyOf(operations);
    }
}

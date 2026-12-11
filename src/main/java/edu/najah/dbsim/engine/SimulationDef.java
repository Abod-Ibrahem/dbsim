package edu.najah.dbsim.engine;

import java.util.List;

/** Everything the engine needs to know about a simulation. */
public record SimulationDef(List<ItemDef> items, List<TxnDef> transactions, List<OpRef> schedule) {

    public SimulationDef {
        items = List.copyOf(items);
        transactions = List.copyOf(transactions);
        schedule = List.copyOf(schedule);
    }

    public OpDef operation(OpRef ref) {
        for (TxnDef txn : transactions) {
            if (txn.label().equals(ref.txn())) {
                return txn.operations().get(ref.seq() - 1);
            }
        }
        throw new IllegalArgumentException("Unknown transaction " + ref.txn());
    }
}

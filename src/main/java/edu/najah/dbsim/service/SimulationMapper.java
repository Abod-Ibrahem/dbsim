package edu.najah.dbsim.service;

import edu.najah.dbsim.engine.ItemDef;
import edu.najah.dbsim.engine.NaturalOrder;
import edu.najah.dbsim.engine.OpDef;
import edu.najah.dbsim.engine.OpRef;
import edu.najah.dbsim.engine.SimulationDef;
import edu.najah.dbsim.engine.TxnDef;
import edu.najah.dbsim.model.DataItem;
import edu.najah.dbsim.model.Operation;
import edu.najah.dbsim.model.SimTransaction;
import edu.najah.dbsim.model.Simulation;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Converts a simulation between the database and the engine. */
final class SimulationMapper {

    /** The database keys of the parts of a simulation. */
    record Ids(Map<String, Integer> items, Map<String, Integer> transactions, Map<OpRef, Integer> operations) {
    }

    private SimulationMapper() {
    }

    static SimulationDef toDefinition(Simulation simulation) {
        List<ItemDef> items = simulation.getItems().stream()
                .sorted(Comparator.comparing(DataItem::getItemKey, NaturalOrder.LABELS))
                .map(i -> new ItemDef(i.getItemKey(), i.getInitialValue())).toList();
        List<SimTransaction> sorted = simulation.getTransactions().stream()
                .sorted(Comparator.comparing(SimTransaction::getLabel, NaturalOrder.LABELS)).toList();
        List<TxnDef> transactions = sorted.stream()
                .map(t -> new TxnDef(t.getLabel(), t.getOperations().stream().map(SimulationMapper::toOperation).toList()))
                .toList();
        List<OpRef> schedule = sorted.stream().flatMap(t -> t.getOperations().stream())
                .sorted(Comparator.comparing(Operation::getSchedulePosition))
                .map(o -> new OpRef(o.getTransaction().getLabel(), o.getSeqInTxn())).toList();
        return new SimulationDef(items, transactions, schedule);
    }

    private static OpDef toOperation(Operation o) {
        return new OpDef(o.getSeqInTxn(), o.getOpType(), o.getItem() == null ? null : o.getItem().getItemKey(),
                o.getPredicate() != null ? o.getPredicate() : o.getWriteValue());
    }

    static Ids ids(Simulation simulation) {
        Ids ids = new Ids(new HashMap<>(), new HashMap<>(), new HashMap<>());
        simulation.getItems().forEach(i -> ids.items().put(i.getItemKey(), i.getItemId()));
        for (SimTransaction t : simulation.getTransactions()) {
            ids.transactions().put(t.getLabel(), t.getTransactionId());
            t.getOperations().forEach(o -> ids.operations().put(
                    new OpRef(t.getLabel(), o.getSeqInTxn()), o.getOperationId()));
        }
        return ids;
    }

    /** Adds the parts of the definition to a simulation that has none. */
    static void fill(Simulation simulation, SimulationDef definition, Map<String, String> descriptions) {
        Map<String, DataItem> items = new HashMap<>();
        definition.items().forEach(i -> items.put(i.key(), simulation.addItem(i.key(), i.value())));
        for (TxnDef txn : definition.transactions()) {
            SimTransaction t = simulation.addTransaction(txn.label(), descriptions.get(txn.label()));
            for (OpDef op : txn.operations()) {
                int position = definition.schedule().indexOf(new OpRef(txn.label(), op.seq())) + 1;
                t.addOperation(op.type(), items.get(op.item()), op.value(), position);
            }
        }
    }
}

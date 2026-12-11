package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.OpType;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Checks a simulation before it is saved or run. */
public final class SimulationValidator {

    private static final Set<OpType> SUPPORTED = EnumSet.of(OpType.READ, OpType.WRITE, OpType.COMMIT, OpType.ABORT);

    private SimulationValidator() {
    }

    /** The problems, in words for the user. An empty list means that everything is fine. */
    public static List<String> check(SimulationDef def) {
        List<String> problems = new ArrayList<>();
        if (def.items().isEmpty()) {
            problems.add("Add at least one item.");
        }
        if (def.transactions().isEmpty()) {
            problems.add("Add at least one transaction.");
        }
        Set<String> items = new HashSet<>();
        for (ItemDef item : def.items()) {
            checkName("item", item.key(), 32, items, problems);
            if (item.value() == null || item.value().isBlank()) {
                problems.add("The item " + item.key() + " needs a starting value.");
            }
        }
        Set<String> labels = new HashSet<>();
        for (TxnDef txn : def.transactions()) {
            checkName("transaction", txn.label(), 16, labels, problems);
            checkTransaction(txn, items, problems);
        }
        checkSchedule(def, problems);
        return problems;
    }

    private static void checkName(String kind, String name, int maxLength, Set<String> used, List<String> problems) {
        if (name == null || !name.matches("[A-Za-z][A-Za-z0-9_]*")) {
            problems.add("The " + kind + " name \"" + name
                    + "\" must start with a letter and contain only letters, digits and _.");
        } else if (name.length() > maxLength) {
            problems.add("The " + kind + " name " + name + " is longer than " + maxLength + " characters.");
        }
        if (!used.add(name)) {
            problems.add("The " + kind + " name " + name + " is used twice.");
        }
    }

    private static void checkTransaction(TxnDef txn, Set<String> items, List<String> problems) {
        List<OpDef> operations = txn.operations();
        for (int i = 0; i < operations.size(); i++) {
            OpDef op = operations.get(i);
            if (!SUPPORTED.contains(op.type())) {
                problems.add(txn.label() + ": " + op.type() + " is not supported.");
                continue;
            }
            boolean ends = op.type() == OpType.COMMIT || op.type() == OpType.ABORT;
            if (ends && i < operations.size() - 1) {
                problems.add(txn.label() + " may have " + op.type() + " only as its last operation.");
            }
            if (!ends && !items.contains(op.item())) {
                problems.add(txn.label() + ": the item " + op.item() + " does not exist.");
            }
            if (op.type() == OpType.WRITE && (op.value() == null || op.value().isBlank())) {
                problems.add(txn.label() + ": the WRITE on " + op.item() + " needs a value.");
            }
        }
        OpType last = operations.isEmpty() ? null : operations.getLast().type();
        if (last != OpType.COMMIT && last != OpType.ABORT) {
            problems.add(txn.label() + " must end with COMMIT or ABORT.");
        }
    }

    private static void checkSchedule(SimulationDef def, List<String> problems) {
        Set<OpRef> all = new HashSet<>();
        for (TxnDef txn : def.transactions()) {
            for (int seq = 1; seq <= txn.operations().size(); seq++) {
                all.add(new OpRef(txn.label(), seq));
            }
        }
        if (def.schedule().size() != all.size() || !new HashSet<>(def.schedule()).equals(all)) {
            problems.add("The schedule must contain every operation exactly once.");
        }
        Map<String, Integer> reached = new HashMap<>();
        Set<String> wrong = new HashSet<>();
        for (OpRef ref : def.schedule()) {
            Integer before = reached.put(ref.txn(), ref.seq());
            if (before != null && before > ref.seq() && wrong.add(ref.txn())) {
                problems.add("The schedule does not keep the order of " + ref.txn() + ".");
            }
        }
    }
}

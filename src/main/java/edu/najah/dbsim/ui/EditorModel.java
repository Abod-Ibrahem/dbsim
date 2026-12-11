package edu.najah.dbsim.ui;

import edu.najah.dbsim.engine.ItemDef;
import edu.najah.dbsim.engine.OpDef;
import edu.najah.dbsim.engine.OpRef;
import edu.najah.dbsim.engine.SimulationDef;
import edu.najah.dbsim.engine.TxnDef;
import edu.najah.dbsim.model.OpType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The logic of the simulation editor, without the screen. The editor shows one list of steps. The order
 * of the operations in each transaction follows from it, so it always fits the schedule.
 */
final class EditorModel {

    /** One line of the schedule. */
    record Step(String txn, OpType type, String item, String value) {

        @Override
        public String toString() {
            return new OpDef(0, type, item, value).toString();
        }
    }

    private EditorModel() {
    }

    static SimulationDef definition(List<ItemDef> items, List<String> labels, List<Step> steps) {
        Map<String, List<OpDef>> operations = new LinkedHashMap<>();
        labels.forEach(label -> operations.put(label, new ArrayList<>()));
        List<OpRef> schedule = new ArrayList<>();
        for (Step step : steps) {
            List<OpDef> list = operations.get(step.txn());
            list.add(new OpDef(list.size() + 1, step.type(), step.item(), step.value()));
            schedule.add(new OpRef(step.txn(), list.size()));
        }
        List<TxnDef> transactions = operations.entrySet().stream()
                .map(e -> new TxnDef(e.getKey(), e.getValue())).toList();
        return new SimulationDef(items, transactions, schedule);
    }

    static List<Step> steps(SimulationDef def) {
        return def.schedule().stream().map(ref -> {
            OpDef op = def.operation(ref);
            return new Step(ref.txn(), op.type(), op.item(), op.value());
        }).toList();
    }

    /** The first of T1, T2, T3 ... that is free. */
    static String nextLabel(String prefix, Collection<String> used) {
        int number = 1;
        while (used.contains(prefix + number)) {
            number++;
        }
        return prefix + number;
    }

    /** What the user typed, as JSON: numbers, true, false, null and JSON stay as they are; other text gets quotes. */
    static String json(String typed) {
        String text = typed.trim();
        boolean isJson = text.matches("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?|true|false|null")
                || text.startsWith("\"") || text.startsWith("{") || text.startsWith("[");
        if (text.isEmpty() || isJson) {
            return text;
        }
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}

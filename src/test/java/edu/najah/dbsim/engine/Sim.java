package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.OpType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Builds simulations from the short notation of the docs, such as "R1(A) W1(A,70) C1". */
final class Sim {

    private static final Pattern OPERATION = Pattern.compile("([RWCA])(\\d+)(?:\\((\\w+)(?:,(\\w+))?\\))?");

    private Sim() {
    }

    static SimulationDef of(Map<String, String> items, String schedule) {
        Map<String, List<OpDef>> operations = new TreeMap<>(NaturalOrder.LABELS);
        List<OpRef> order = new ArrayList<>();
        for (String part : schedule.split(" ")) {
            Matcher m = OPERATION.matcher(part);
            if (!m.matches()) {
                throw new IllegalArgumentException(part);
            }
            OpType type = switch (m.group(1)) {
                case "R" -> OpType.READ;
                case "W" -> OpType.WRITE;
                case "C" -> OpType.COMMIT;
                default -> OpType.ABORT;
            };
            String label = "T" + m.group(2);
            List<OpDef> list = operations.computeIfAbsent(label, l -> new ArrayList<>());
            list.add(new OpDef(list.size() + 1, type, m.group(3), m.group(4)));
            order.add(new OpRef(label, list.size()));
        }
        List<ItemDef> itemDefs = new TreeMap<>(items).entrySet().stream()
                .map(e -> new ItemDef(e.getKey(), e.getValue())).toList();
        List<TxnDef> txnDefs = operations.entrySet().stream()
                .map(e -> new TxnDef(e.getKey(), e.getValue())).toList();
        return new SimulationDef(itemDefs, txnDefs, order);
    }

    static Engine finish(SimulationDef def, RunSettings settings) {
        Engine engine = new Engine(def, settings);
        while (!engine.isFinished()) {
            engine.step();
        }
        return engine;
    }
}

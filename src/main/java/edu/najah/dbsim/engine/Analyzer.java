package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.EdgeType;
import edu.najah.dbsim.model.OpType;
import edu.najah.dbsim.model.Phenomenon;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Checks the history of a finished run: is it serializable, which anomalies, how recoverable. */
final class Analyzer {

    private final List<Action> history;
    private final Map<String, Integer> commitSteps = new TreeMap<>(NaturalOrder.LABELS);
    private final Map<String, Integer> endSteps = new TreeMap<>(NaturalOrder.LABELS);
    private final Set<Analysis.Edge> edges = new LinkedHashSet<>();
    private final List<Anomaly> anomalies = new ArrayList<>();

    private Analyzer(List<Action> history) {
        this.history = history;
        for (Action action : history) {
            if (action.type() == OpType.COMMIT) {
                commitSteps.put(action.txn(), action.step());
            }
            if (action.type() == OpType.COMMIT || action.type() == OpType.ABORT) {
                endSteps.put(action.txn(), action.step());
            }
        }
    }

    static Analysis analyze(List<Action> history) {
        Analyzer analyzer = new Analyzer(history);
        analyzer.findConflicts();
        analyzer.findDirtyReads();
        analyzer.findCycles();
        List<String> order = analyzer.serialOrder();
        boolean serializable = order.size() == analyzer.commitSteps.size();
        return new Analysis(serializable, serializable ? order : List.of(), List.copyOf(analyzer.edges),
                List.copyOf(analyzer.anomalies), analyzer.recoverability());
    }

    private boolean committed(String txn) {
        return commitSteps.containsKey(txn);
    }

    /** The committed writes of an item, oldest first. */
    private List<Action> writes(String item) {
        return history.stream().filter(a -> a.type() == OpType.WRITE && a.item().equals(item) && committed(a.txn()))
                .toList();
    }

    // ---- Conflict graph: only committed transactions ----

    private void findConflicts() {
        for (Action action : history) {
            if (action.item() == null || !committed(action.txn())) {
                continue;
            }
            List<Action> writes = writes(action.item());
            if (action.type() == OpType.WRITE) {
                int index = writes.indexOf(action);
                if (index > 0) {
                    addEdge(writes.get(index - 1).txn(), action.txn(), action.item(), EdgeType.WW, action.step());
                }
            } else if (action.writer() == null || committed(action.writer())) {
                addReadEdges(action, writes);
            }
        }
    }

    private void addReadEdges(Action read, List<Action> writes) {
        if (read.writer() != null) {
            addEdge(read.writer(), read.txn(), read.item(), EdgeType.WR, read.step());
        }
        for (Action write : writes) {
            if (write.version() > read.version()) {
                addEdge(read.txn(), write.txn(), read.item(), EdgeType.RW, Math.max(read.step(), write.step()));
                return;
            }
        }
    }

    private void addEdge(String from, String to, String item, EdgeType type, int step) {
        boolean known = edges.stream().anyMatch(e -> e.from().equals(from) && e.to().equals(to)
                && e.item().equals(item) && e.type() == type);
        if (!from.equals(to) && !known) {
            edges.add(new Analysis.Edge(from, to, item, type, step));
        }
    }

    /** Takes out transactions that nothing comes before. What is left over is in or behind a cycle. */
    private List<String> serialOrder() {
        List<String> order = new ArrayList<>();
        Set<String> left = new TreeSet<>(NaturalOrder.LABELS);
        left.addAll(commitSteps.keySet());
        while (true) {
            String first = left.stream().filter(t -> edges.stream()
                    .noneMatch(e -> e.to().equals(t) && left.contains(e.from()))).findFirst().orElse(null);
            if (first == null) {
                return order;
            }
            left.remove(first);
            order.add(first);
        }
    }

    // ---- Anomalies ----

    private void findDirtyReads() {
        Set<String> reported = new HashSet<>();
        for (Action read : history) {
            if (read.type() != OpType.READ || !committed(read.txn()) || read.writer() == null
                    || read.writer().equals(read.txn())) {
                continue;
            }
            String reader = read.txn();
            String writer = read.writer();
            Map<String, String> members = Map.of(reader, "READER", writer, "WRITER");
            if (!committed(writer)) {
                if (reported.add("G1A " + reader + " " + writer)) {
                    add(Phenomenon.G1A, "Dirty read", "Dirty read: " + reader + " read " + read.item()
                            + " written by " + writer + ", which then aborted", members);
                }
            } else if (changedAgain(read) && reported.add("G1B " + reader + " " + writer)) {
                add(Phenomenon.G1B, "Intermediate read", "Intermediate read: " + reader + " read a value of "
                        + read.item() + " that " + writer + " changed again later", members);
            }
        }
    }

    private boolean changedAgain(Action read) {
        return history.stream().anyMatch(w -> w.type() == OpType.WRITE && w.txn().equals(read.writer())
                && w.item().equals(read.item()) && w.version() > read.version());
    }

    private void findCycles() {
        Graph graph = new Graph();
        edges.forEach(e -> graph.add(e.from(), e.to()));
        List<Set<String>> reported = new ArrayList<>();
        anomalies.stream().filter(a -> a.phenomenon() == Phenomenon.G1B)
                .forEach(a -> reported.add(a.members().keySet()));
        for (String node : graph.nodes()) {
            List<String> cycle = graph.shortestCycle(node);
            if (!cycle.isEmpty() && reported.stream().noneMatch(cycle::containsAll)) {
                reported.add(Set.copyOf(cycle));
                report(cycle);
            }
        }
    }

    private void report(List<String> cycle) {
        List<Analysis.Edge> hops = new ArrayList<>();
        for (int i = 0; i < cycle.size(); i++) {
            hops.add(strongestEdge(cycle.get(i), cycle.get((i + 1) % cycle.size())));
        }
        List<Analysis.Edge> antiDependencies = hops.stream().filter(e -> e.type() == EdgeType.RW).toList();
        Phenomenon phenomenon;
        String name;
        switch (antiDependencies.size()) {
            case 0 -> {
                boolean onlyWrites = hops.stream().allMatch(e -> e.type() == EdgeType.WW);
                phenomenon = onlyWrites ? Phenomenon.G0 : Phenomenon.G1C;
                name = onlyWrites ? "Dirty write" : "Circular information flow";
            }
            case 1 -> {
                phenomenon = Phenomenon.G_SINGLE;
                name = singleName(antiDependencies.getFirst(), cycle.size());
            }
            default -> {
                phenomenon = Phenomenon.G2_ITEM;
                name = "Write skew";
            }
        }
        Set<String> items = new TreeSet<>(NaturalOrder.LABELS);
        hops.forEach(e -> items.add(e.item()));
        add(phenomenon, name, name + " on " + String.join(", ", items) + ": " + String.join(" -> ", cycle)
                + " -> " + cycle.getFirst(), roles(cycle, items));
    }

    /** Of the edges between two transactions, one that is not an anti-dependency if there is one. */
    private Analysis.Edge strongestEdge(String from, String to) {
        Analysis.Edge best = null;
        for (Analysis.Edge edge : edges) {
            boolean matches = edge.from().equals(from) && edge.to().equals(to);
            if (matches && (best == null || rank(edge) < rank(best))) {
                best = edge;
            }
        }
        return best;
    }

    private static int rank(Analysis.Edge edge) {
        return switch (edge.type()) {
            case WW -> 0;
            case WR -> 1;
            default -> 2;
        };
    }

    /** The name of a cycle with one anti-dependency: a read whose value the other transaction replaced. */
    private String singleName(Analysis.Edge read, int cycleLength) {
        if (cycleLength == 2 && hasEdgeBack(read, EdgeType.WR)) {
            return "Non-repeatable read";
        }
        if (cycleLength == 2 && hasEdgeBack(read, EdgeType.WW)) {
            return "Lost update";
        }
        return "Read skew";
    }

    private boolean hasEdgeBack(Analysis.Edge edge, EdgeType type) {
        return edges.stream().anyMatch(e -> e.from().equals(edge.to()) && e.to().equals(edge.from())
                && e.item().equals(edge.item()) && e.type() == type);
    }

    private Map<String, String> roles(Collection<String> txns, Set<String> items) {
        Map<String, String> roles = new TreeMap<>(NaturalOrder.LABELS);
        for (String txn : txns) {
            boolean reads = did(txn, OpType.READ, items);
            boolean writes = did(txn, OpType.WRITE, items);
            roles.put(txn, reads && writes ? "READER_WRITER" : writes ? "WRITER" : "READER");
        }
        return roles;
    }

    private boolean did(String txn, OpType type, Set<String> items) {
        return history.stream().anyMatch(a -> a.txn().equals(txn) && a.type() == type && items.contains(a.item()));
    }

    private void add(Phenomenon phenomenon, String name, String description, Map<String, String> members) {
        Map<String, String> sorted = new TreeMap<>(NaturalOrder.LABELS);
        sorted.putAll(members);
        anomalies.add(new Anomaly(phenomenon, name, description, sorted));
    }

    // ---- Recoverability: all transactions ----

    private Recoverability recoverability() {
        boolean strict = true;
        boolean cascadeless = true;
        boolean recoverable = true;
        for (int i = 0; i < history.size(); i++) {
            Action action = history.get(i);
            if (action.type() == OpType.WRITE && overwritesUncommitted(action, i)) {
                strict = false;
            }
            boolean readsFromOther = action.type() == OpType.READ && action.writer() != null
                    && !action.writer().equals(action.txn());
            if (!readsFromOther) {
                continue;
            }
            Integer writerCommit = commitSteps.get(action.writer());
            if (writerCommit == null || writerCommit > action.step()) {
                strict = false;
                cascadeless = false;
            }
            Integer readerCommit = commitSteps.get(action.txn());
            if (readerCommit != null && (writerCommit == null || writerCommit > readerCommit)) {
                recoverable = false;
            }
        }
        if (!recoverable) {
            return Recoverability.NON_RECOVERABLE;
        }
        if (!cascadeless) {
            return Recoverability.RECOVERABLE;
        }
        return strict ? Recoverability.STRICT : Recoverability.CASCADELESS;
    }

    private boolean overwritesUncommitted(Action write, int index) {
        return history.subList(0, index).stream().anyMatch(a -> a.type() == OpType.WRITE
                && a.item().equals(write.item()) && !a.txn().equals(write.txn())
                && endSteps.getOrDefault(a.txn(), Integer.MAX_VALUE) > write.step());
    }
}

package edu.najah.dbsim.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** A graph of transactions. Used for the wait-for graph and the conflict graph. */
final class Graph {

    private final Map<String, Set<String>> edges = new TreeMap<>(NaturalOrder.LABELS);

    void add(String from, String to) {
        edges.computeIfAbsent(from, f -> new TreeSet<>(NaturalOrder.LABELS)).add(to);
        edges.computeIfAbsent(to, t -> new TreeSet<>(NaturalOrder.LABELS));
    }

    Set<String> nodes() {
        return edges.keySet();
    }

    /** The first cycle, starting at its smallest label, or an empty list. */
    List<String> findCycle() {
        for (String start : nodes()) {
            List<String> cycle = shortestCycle(start);
            if (!cycle.isEmpty()) {
                return cycle;
            }
        }
        return List.of();
    }

    /** The shortest cycle through this node, starting at it, or an empty list. Breadth-first search. */
    List<String> shortestCycle(String start) {
        Map<String, String> cameFrom = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            String node = queue.remove();
            for (String next : edges.getOrDefault(node, Set.of())) {
                if (next.equals(start)) {
                    List<String> cycle = new ArrayList<>();
                    for (String n = node; n != null; n = cameFrom.get(n)) {
                        cycle.addFirst(n);
                    }
                    return cycle;
                }
                if (!cameFrom.containsKey(next)) {
                    cameFrom.put(next, node);
                    queue.add(next);
                }
            }
        }
        return List.of();
    }
}

package edu.najah.dbsim.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class GraphTest {

    /** Makes a graph from edges such as "T1 T2". */
    private static Graph graph(String... edges) {
        Graph graph = new Graph();
        for (String edge : edges) {
            graph.add(edge.split(" ")[0], edge.split(" ")[1]);
        }
        return graph;
    }

    @Test
    void aChainHasNoCycle() {
        assertEquals(List.of(), graph("T1 T2", "T2 T3", "T1 T3").findCycle());
    }

    @Test
    void theCycleStartsAtTheSmallestLabel() {
        assertEquals(List.of("T2", "T10", "T3"), graph("T3 T2", "T2 T10", "T10 T3").findCycle());
    }

    @Test
    void transactionsOutsideTheCycleAreNotPartOfIt() {
        assertEquals(List.of("T2", "T3"), graph("T1 T2", "T2 T3", "T3 T2", "T3 T4").findCycle());
    }
}

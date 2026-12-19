package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.EdgeType;
import java.util.List;

public record Analysis(boolean serializable, List<String> serialOrder, List<Edge> conflicts, List<Anomaly> anomalies,
                       Recoverability recoverability) {

    public record Edge(String from, String to, String item, EdgeType type, int step) {
    }
}

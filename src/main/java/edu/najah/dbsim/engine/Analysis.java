package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.EdgeType;
import java.util.List;

/** What can be said about a finished run. The serial order is empty if it is not serializable. */
public record Analysis(boolean serializable, List<String> serialOrder, List<Edge> conflicts, List<Anomaly> anomalies,
                       Recoverability recoverability) {

    /** The first transaction comes before the second one, because of this item. */
    public record Edge(String from, String to, String item, EdgeType type, int step) {
    }
}

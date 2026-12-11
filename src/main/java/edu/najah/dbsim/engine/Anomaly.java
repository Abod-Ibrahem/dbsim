package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.Phenomenon;
import java.util.Map;

/** A problem found in a finished run. The members map each transaction to its role. */
public record Anomaly(Phenomenon phenomenon, String name, String description, Map<String, String> members) {
}

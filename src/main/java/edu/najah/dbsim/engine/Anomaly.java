package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.Phenomenon;
import java.util.Map;

public record Anomaly(Phenomenon phenomenon, String name, String description, Map<String, String> members) {
}

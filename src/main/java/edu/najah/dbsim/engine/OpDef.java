package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.OpType;

/** One operation. The item is null for COMMIT and ABORT; the value is only for WRITE. */
public record OpDef(int seq, OpType type, String item, String value) {

    @Override
    public String toString() {
        return switch (type) {
            case COMMIT, ABORT -> type.name();
            case WRITE, INSERT -> type + "(" + item + ", " + value + ")";
            case SCAN -> "SCAN(" + value + ")";
            default -> type + "(" + item + ")";
        };
    }
}

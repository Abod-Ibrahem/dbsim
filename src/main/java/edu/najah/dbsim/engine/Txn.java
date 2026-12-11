package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.TxnStatus;
import java.util.List;

/** A running transaction inside the engine. */
final class Txn {

    final String label;
    final List<OpDef> operations;
    /** How many operations are done. */
    int next;
    TxnStatus status = TxnStatus.ACTIVE;
    Integer startTs;
    Integer commitTs;
    String abortReason;

    Txn(TxnDef def) {
        label = def.label();
        operations = def.operations();
    }

    boolean isFinished() {
        return status == TxnStatus.COMMITTED || status == TxnStatus.ABORTED;
    }

    /** Both must have started. Only a started transaction can wait for or hold something. */
    boolean isOlderThan(Txn other) {
        return startTs < other.startTs;
    }
}

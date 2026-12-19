package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.TxnStatus;
import java.util.List;

final class Txn {

    final String label;
    final List<OpDef> operations;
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

    boolean isOlderThan(Txn other) {
        return startTs < other.startTs;
    }
}

package edu.najah.dbsim.engine;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** The part of the engine that decides whether an operation may run: with locks or with versions. */
interface ConcurrencyControl {

    /**
     * Runs a READ or WRITE.
     *
     * @return false if the transaction has to wait or was aborted instead
     */
    boolean execute(Txn txn, OpDef op);

    /** Called after the transaction committed. */
    void commit(Txn txn);

    /** Called after the transaction aborted. Undoes its changes. */
    void abort(Txn txn);

    /** Who waits for whom at this moment. */
    Set<Wait> waits();

    Map<String, String> values();

    List<EngineState.Lock> locks();

    List<EngineState.Version> versions();
}

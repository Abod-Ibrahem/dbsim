package edu.najah.dbsim.engine;

import java.util.List;
import java.util.Map;
import java.util.Set;

interface ConcurrencyControl {

    boolean execute(Txn txn, OpDef op);

    void commit(Txn txn);

    void abort(Txn txn);

    Set<Wait> waits();

    Map<String, String> values();

    List<EngineState.Lock> locks();

    List<EngineState.Version> versions();
}

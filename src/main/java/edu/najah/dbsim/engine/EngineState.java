package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.LockMode;
import edu.najah.dbsim.model.TxnStatus;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A picture of the engine after a step. It never changes. Locks are only used by Strict 2PL, and
 * versions only by MVCC; the other list is empty.
 */
public record EngineState(int step, boolean finished, List<Txn> transactions, Map<String, String> values,
                          List<Lock> locks, List<Version> versions, List<WaitEdge> waitEdges,
                          List<Deadlock> deadlocks) {

    public EngineState {
        transactions = List.copyOf(transactions);
        values = copy(values);
        locks = List.copyOf(locks);
        versions = List.copyOf(versions);
        waitEdges = List.copyOf(waitEdges);
        deadlocks = List.copyOf(deadlocks);
    }

    /** nextSeq is the number of the next operation. startTs and commitTs are steps. */
    public record Txn(String label, TxnStatus status, Integer startTs, Integer commitTs, String abortReason,
                      int nextSeq, List<String> waitingFor) {

        public Txn {
            waitingFor = List.copyOf(waitingFor);
        }
    }

    /** The first request in the queue is the next one to get the lock. */
    public record Lock(String item, Map<String, LockMode> holders, List<Request> queue) {

        public Lock {
            holders = copy(holders);
            queue = List.copyOf(queue);
        }
    }

    public record Request(String txn, LockMode mode) {
    }

    /** Version 0 is the starting value and has no writer. commitTs is null until it is committed. */
    public record Version(String item, int number, String value, String writer, int createdStep, Integer commitTs,
                          boolean aborted) {
    }

    /** resolvedStep is null while the wait lasts. */
    public record WaitEdge(String waiter, String holder, String item, int detectedStep, Integer resolvedStep) {
    }

    public record Deadlock(List<String> cycle, String victim, int step) {

        public Deadlock {
            cycle = List.copyOf(cycle);
        }
    }

    public Txn transaction(String label) {
        return transactions.stream().filter(t -> t.label().equals(label)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown transaction " + label));
    }

    public Lock lock(String item) {
        return locks.stream().filter(l -> l.item().equals(item)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No lock entry for " + item));
    }

    /** Map.copyOf would lose the order. */
    private static <V> Map<String, V> copy(Map<String, V> map) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }
}

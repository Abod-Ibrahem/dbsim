package edu.najah.dbsim.engine;

import edu.najah.dbsim.model.LockMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Who holds and who waits for the lock of each item. */
final class LockTable {

    record Request(String txn, LockMode mode, boolean upgrade) {
    }

    private static final class Entry {
        final Map<String, LockMode> holders = new TreeMap<>(NaturalOrder.LABELS);
        final List<Request> queue = new ArrayList<>();
    }

    private final Map<String, Entry> entries = new TreeMap<>(NaturalOrder.LABELS);

    LockTable(List<ItemDef> items) {
        items.forEach(item -> entries.put(item.key(), new Entry()));
    }

    Set<String> items() {
        return Collections.unmodifiableSet(entries.keySet());
    }

    /** The mode the transaction holds, or null. */
    LockMode held(String txn, String item) {
        return entries.get(item).holders.get(txn);
    }

    /** The transactions that stop this new request: holders and, unless it is an upgrade, earlier requests. */
    Set<String> blockers(String txn, String item, LockMode mode) {
        Entry entry = entries.get(item);
        Set<String> blockers = conflictingHolders(entry, txn, mode);
        if (!entry.holders.containsKey(txn)) {
            entry.queue.stream().filter(r -> conflict(r.mode(), mode)).forEach(r -> blockers.add(r.txn()));
        }
        return blockers;
    }

    void grant(String txn, String item, LockMode mode) {
        entries.get(item).holders.put(txn, mode);
    }

    /** Adds the request to the queue, upgrades before the others, and returns its position from 1. */
    int enqueue(String txn, String item, LockMode mode) {
        Entry entry = entries.get(item);
        boolean upgrade = entry.holders.containsKey(txn);
        int index = entry.queue.size();
        if (upgrade) {
            index = (int) entry.queue.stream().filter(Request::upgrade).count();
        }
        entry.queue.add(index, new Request(txn, mode, upgrade));
        return index + 1;
    }

    LockMode release(String txn, String item) {
        return entries.get(item).holders.remove(txn);
    }

    /** Removes the waiting request of the transaction. */
    void cancel(String txn) {
        entries.values().forEach(entry -> entry.queue.removeIf(r -> r.txn().equals(txn)));
    }

    /** Takes the first request out of the queue and grants it, or returns null if it has to wait longer. */
    Request grantNext(String item) {
        Entry entry = entries.get(item);
        if (entry.queue.isEmpty()) {
            return null;
        }
        Request first = entry.queue.getFirst();
        if (!conflictingHolders(entry, first.txn(), first.mode()).isEmpty()) {
            return null;
        }
        entry.queue.removeFirst();
        entry.holders.put(first.txn(), first.mode());
        return first;
    }

    Set<Wait> waits() {
        Set<Wait> waits = new LinkedHashSet<>();
        entries.forEach((item, entry) -> {
            for (int i = 0; i < entry.queue.size(); i++) {
                Request request = entry.queue.get(i);
                conflictingHolders(entry, request.txn(), request.mode())
                        .forEach(holder -> waits.add(new Wait(request.txn(), holder, item)));
                entry.queue.subList(0, i).stream().filter(r -> conflict(r.mode(), request.mode()))
                        .forEach(r -> waits.add(new Wait(request.txn(), r.txn(), item)));
            }
        });
        return waits;
    }

    List<EngineState.Lock> snapshot() {
        List<EngineState.Lock> locks = new ArrayList<>();
        entries.forEach((item, entry) -> {
            Map<String, LockMode> holders = new TreeMap<>(NaturalOrder.LABELS);
            holders.putAll(entry.holders);
            locks.add(new EngineState.Lock(item, Collections.unmodifiableMap(holders),
                    entry.queue.stream().map(r -> new EngineState.Request(r.txn(), r.mode())).toList()));
        });
        return locks;
    }

    private static Set<String> conflictingHolders(Entry entry, String txn, LockMode mode) {
        Set<String> result = new LinkedHashSet<>();
        entry.holders.forEach((holder, held) -> {
            if (!holder.equals(txn) && conflict(held, mode)) {
                result.add(holder);
            }
        });
        return result;
    }

    /** Only two shared locks are compatible. */
    private static boolean conflict(LockMode a, LockMode b) {
        return a == LockMode.X || b == LockMode.X;
    }
}

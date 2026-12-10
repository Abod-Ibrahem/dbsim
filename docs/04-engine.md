# 04 — Concurrency Engine (`dbsim-engine`)

The engine is the heart of the project. It is a **pure, deterministic Java library**: no Spring, no
JavaFX, no database, no clock, no randomness, no I/O. It turns a simulation definition + configuration
into a sequence of steps, each producing events and a new state. `dbsim-app` maps database rows to the
engine model, persists the events and deltas, and draws the state.

## 1. Public API (sketch — keep the shape, names may be refined)

```java
// Input model (immutable records)
record SimulationDef(List<ItemDef> items, List<TxnDef> txns, List<OpRef> schedule) {}
record ItemDef(String key, JsonValue initialValue) {}           // JSON null  ⇒ row absent (for INSERT)
record TxnDef(String label, List<OpDef> ops) {}
record OpDef(int seq, OpType type, String itemKey, JsonValue value, Predicate predicate) {}
record OpRef(String txnLabel, int seq) {}                         // global schedule order
record ExecutionConfig(ConcurrencyMode mode, IsolationLevel isolation,
                       DeadlockPolicyKind deadlockPolicy, boolean restartAborted,
                       int maxSteps, int timeoutSteps, int maxRestarts) {}

// Engine
public final class Engine {
    public static EngineState start(SimulationDef def, ExecutionConfig cfg);   // validates, step 0
    public static StepResult step(EngineState state);                          // pure: old → new
    public static EngineState replay(SimulationDef def, ExecutionConfig cfg, int steps);
    public static AnalysisResult analyze(EngineState finished);                // §8
    public void addListener(EngineListener l);                                 // Observer (optional facade)
}
record StepResult(EngineState state, List<EngineEvent> events, StepDeltas deltas, boolean finished) {}
```

`EngineState` is immutable (persistent collections or defensive copies). It contains: step number,
per-transaction runtime (status, start_ts, commit_ts, next op index, restart count, waiting info,
held locks, snapshot ts, read set, write set, SSI flags), lock table, wait queues, version store (or
in-place values + undo log for locking modes), pending queue, history (executed operations with
read-from information), dependency edges, deadlocks, anomalies found so far.

`Predicate` (for SCAN) is a small AST: equality / comparison on row attributes combined with AND/OR,
e.g. `{"and":[{"eq":["shift",1]},{"eq":["on_call",true]}]}`. Rows are JSON objects; scalar items never
match predicates.

Validation in `start` (also exposed for the editor as `SimulationValidator`):
- every transaction ends with exactly one COMMIT or ABORT as its last op (BR-22);
- the schedule contains every op exactly once and respects each transaction's own order (BR-17);
- WRITE/INSERT have a value, SCAN has a predicate, item keys exist (BR-19/20);
- explicit LOCK_S/LOCK_X/UNLOCK only allowed when mode is BASIC_2PL or STRICT_2PL (BR-23);
- mode × isolation combination valid (same rule as `ck_execution_mode_isolation`).

## 2. Core execution semantics

### 2.1 Issued vs executed schedule
The user's schedule is the **issue order**. The engine executes **one operation per step**:

> At each step, pick the *ready* operation with the smallest issue position. An operation is ready when
> it is its transaction's next operation and the transaction is ACTIVE (not BLOCKED, COMMITTED, ABORTED).

- If the chosen operation **can proceed**, it executes (events emitted) and the transaction advances.
- If it **must wait** (lock conflict, uncommitted version under first-updater-wins), the transaction
  becomes BLOCKED; a `WAIT` lock event and a `BLOCKED` operation event are emitted; the step is consumed.
  The operation stays the transaction's next op and will be retried when the transaction is woken.
- When a transaction is woken (its lock granted, or the version holder finished), it becomes ACTIVE
  again; its pending op becomes ready and runs in a later step, by issue position.
- If **no operation is ready** but some transactions are BLOCKED: run deadlock handling (§5). If the
  policy is TIMEOUT, an "idle" step increments each waiter's wait counter.
- The execution **finishes** when every transaction is COMMITTED or ABORTED (status COMPLETED), or
  fails when `maxSteps` is exceeded or an internal invariant is broken (status FAILED, reason in event).
- Restarted transactions (§6) get issue positions after the current maximum, keeping their internal order.

The executed schedule = the list of operations in the order they actually executed; the step player shows both.

### 2.2 Logical time
`start_ts` = step at which the transaction's first operation executes (2PL) or the snapshot step (MVCC).
`commit_ts` = step of its COMMIT. Ties never happen (one op per step). Priority for wait-die /
wound-wait / youngest-victim = `start_ts` (smaller = older); a transaction that has not started yet is
younger than every started one; final tie-break = label order (`T1` < `T2` < `T10` using natural order).

### 2.3 Values
- Locking modes (2PL): **update in place** with an **undo log** of before-images. ABORT restores
  before-images in reverse order.
- MVCC modes: writes create **versions** (§4); nothing is overwritten.
- `WRITE(A, v)` writes the literal value `v` defined in the simulation (the engine does not evaluate
  application logic — the scenario author encodes what the app would write).
- `INSERT(K, row)` requires the row to be absent (initial value JSON null or previously deleted); else
  the operation is REJECTED and the transaction ABORTED with reason `unique violation`.
- `DELETE(K)` requires the row to be present; else REJECTED (no-op, transaction continues).

### 2.4 Events
Every observable change is an `EngineEvent` with `(step, seqInStep, txnLabel|null, type, message,
details)`; types map 1:1 to the DB enum `event_type` and are stored in `execution_event` (+
`operation_event` / `lock_event`). Order inside a step: lock request outcome, operation outcome, then
consequences (DEADLOCK_DETECTED, VICTIM_ABORTED, releases, grants, STATUS_CHANGE). An S→X upgrade that
must wait is a `WAIT` lock event with `details.upgrade = true`; when it is finally granted the action is
`UPGRADE`. The sample event logs in `docs/database/02_insert_data.sql` (executions 1, 2, 6, 8, 9) follow
exactly this order — use them as the reference. Lock events carry `(item, mode, action,
queuePosition)`; operation events carry `(opRef, outcome, valueRead, versionRead)`. Messages are short
human sentences, e.g. `T2 waits for X(A) held by T1 (queue position 1)`.

## 3. Lock-based mechanisms

### 3.1 Lock manager
- Modes: S and X. Compatibility: S–S only.
- Lock table: item → holders (txn → mode) + FIFO wait queue of requests `(txn, mode, isUpgrade)`.
- Grant rule: a request is granted iff it is compatible with all *other* holders **and** there is no
  earlier incompatible request in the queue (no barging) — except **upgrades** (S→X by a current
  holder), which are placed at the front of the queue and granted as soon as the requester is the
  only holder.
- On release: scan the queue from the front and grant requests while they are grantable; stop at the
  first request that is not grantable (strict FIFO fairness — a later S request never overtakes a
  waiting X request). Emit `GRANT` events and wake the granted transactions.
- Predicate locks (only SERIALIZABLE, for SCAN): `(txn, predicate)` held until end of transaction.
  An INSERT/DELETE/WRITE by another transaction on row `r` conflicts if the predicate matches `r`'s
  before-image **or** after-image. Conflicting writers wait (queue on a pseudo-item `pred:<n>`).

### 3.2 What each operation locks (automatic locking)

| Isolation | READ / SCAN rows | Predicate lock (SCAN) | WRITE / INSERT / DELETE |
|---|---|---|---|
| READ_UNCOMMITTED | no lock (may read dirty values) | no | X, long (until end) |
| READ_COMMITTED | S, **short** (released right after the read, unless the txn holds X) | no | X, long |
| REPEATABLE_READ | S, long | **no** (⇒ phantoms possible) | X, long |
| SERIALIZABLE | S, long | **yes**, long | X, long |

"Long" = until COMMIT/ABORT under STRICT_2PL; under BASIC_2PL see §3.3.

### 3.3 Strict vs Basic 2PL
- **STRICT_2PL:** all long locks released only at COMMIT/ABORT.
- **BASIC_2PL:** a transaction may release a lock early once it has reached its **lock point**, i.e. it
  holds every lock its remaining operations need (the engine knows the whole transaction). After each
  executed operation, if the lock point is reached, release every lock on items that no remaining
  operation accesses (emit `RELEASE`). This allows other transactions to read uncommitted data ⇒
  **cascading aborts** (§6.2) — the main teaching point of Basic vs Strict.

### 3.4 Explicit locking mode
If the simulation contains LOCK_S / LOCK_X / UNLOCK operations, automatic locking is **off**:
- LOCK_S/LOCK_X request the lock (may wait); UNLOCK releases it; COMMIT/ABORT release the rest.
- READ requires S or X held, WRITE/INSERT/DELETE require X held; otherwise the op is REJECTED and the
  transaction ABORTED (`missing lock`).
- 2PL is **not enforced, only checked**: acquiring a lock after any UNLOCK emits a `STATUS_CHANGE`
  warning event `2PL violated by T1 at step k` and sets a flag in the analysis. The schedule still runs,
  so students can see the non-serializable result that the violation causes.
- Under STRICT_2PL an UNLOCK of an X lock before COMMIT is also flagged (`strictness violated`).

## 4. MVCC mechanisms

### 4.1 Version store and visibility
- Each item has a version chain; the initial value is version 0 with `commit_ts = 0`.
- A write creates an **uncommitted** version owned by the writer; at COMMIT all its versions get
  `commit_ts`; at ABORT they are discarded (never visible).
- Snapshot of transaction T: `snap_ts` = the step *before* the snapshot is taken (so it contains every
  commit that happened in earlier steps). T sees a version v iff `v.creator = T`, or v is committed and
  `v.commit_ts ≤ snap_ts`. T reads the newest visible version.
- Snapshot timing by isolation level:
  - READ_UNCOMMITTED: reads the newest version, **even uncommitted** (to demonstrate dirty reads).
  - READ_COMMITTED: new snapshot per operation.
  - REPEATABLE_READ and SNAPSHOT: one snapshot taken at the transaction's first operation (same
    behaviour; REPEATABLE_READ mirrors PostgreSQL where RR = SI).
  - SERIALIZABLE: only with MVCC_SSI (snapshot per transaction + §4.3).

### 4.2 Write–write conflicts (first-updater-wins, as PostgreSQL)
When T writes item x:
1. If another *active* transaction U has an uncommitted version of x → T **waits** for U (a WAIT_FOR
   edge T→U is created; deadlock detection applies, §5).
   - If U aborts → T is woken and retries.
   - If U commits → at READ_COMMITTED T is woken and **proceeds** (its write is applied on top of U's —
     this is how lost updates happen at RC); at REPEATABLE_READ/SNAPSHOT/SERIALIZABLE T is **aborted**
     (`serialization failure`, like SQLSTATE 40001).
2. Else if the newest committed version of x has `commit_ts > T.snap_ts` (and T is not RC) → T is
   aborted immediately (`serialization failure`).
3. Else T creates its version.

### 4.3 SSI (MVCC_SSI, SERIALIZABLE) — Cahill et al. 2008, basic algorithm
- Every read records an **SIREAD** mark `(T, item)`; every SCAN records `(T, predicate)`. Marks survive
  T's commit until every transaction concurrent with T has finished.
- An **rw-antidependency** T → U exists when T read x and a concurrent U writes a newer version of x
  (either order: T reads after U wrote a version invisible to T, or U writes after T's SIREAD).
  Predicate reads create rw edges when U inserts/deletes/updates a row matching the predicate.
- On creating T → U: set `T.outConflict = true`, `U.inConflict = true`; record a `RW` dependency edge.
- **Dangerous structure:** a transaction with both flags set. When one appears, abort — deterministically —
  the transaction executing the current operation if it is still active; otherwise the pivot if it is
  still active; otherwise the other active participant with the youngest `start_ts`. Reason:
  `serialization failure (SSI dangerous structure)`. False positives are acceptable (as in PostgreSQL).

## 5. Deadlocks

- **Wait-for graph (WFG):** edge T → U whenever T waits for a lock held by U (or queued ahead of T with an
  incompatible mode), or for U's uncommitted version (MVCC). Maintain edges as `WAIT_FOR`
  dependency edges with `detected_step`/`resolved_step`.
- Detection runs after every step that adds a WAIT_FOR edge, and whenever no operation is ready.
  Find cycles with DFS starting from nodes in label order; report each cycle once, rotated to start at
  the smallest label.
- Policies:

| Policy | Behaviour |
|---|---|
| DETECT_YOUNGEST (default) | On a cycle, abort the member with the largest `start_ts` |
| DETECT_FEWEST_LOCKS | Abort the member holding the fewest locks; tie → youngest |
| WAIT_DIE (prevention) | Requester older than holder ⇒ waits; younger ⇒ **dies** (aborted immediately) |
| WOUND_WAIT (prevention) | Requester older ⇒ **wounds** holder (holder aborted, requester gets the lock); younger ⇒ waits |
| TIMEOUT | A transaction blocked for more than `timeoutSteps` consecutive steps is aborted |

- Cycle detection runs only for DETECT_* policies. WAIT_DIE and WOUND_WAIT prevent cycles at request
  time; TIMEOUT relies on the timeout alone (WAIT_FOR edges are still recorded for the UI).
- Emit `DEADLOCK_DETECTED` (system event, details: cycle) then `VICTIM_ABORTED` (victim). Persisted as
  a `deadlock` row + `deadlock_member` rows (cycle order) + victim.
- **Starvation guard:** with `restartAborted`, a restarted transaction keeps its original `start_ts`
  for priority purposes (it gets older, so it eventually wins).

## 6. Aborts, restarts, recoverability

### 6.1 Abort
Release locks (2PL) or discard versions (MVCC); undo before-images (2PL); emit `ABORT` with reason;
remove remaining operations from the pending queue. Reasons: `user abort`, `deadlock victim`,
`wait-die`, `wounded`, `timeout`, `serialization failure`, `cascading abort`, `missing lock`,
`unique violation`.

### 6.2 Cascading aborts
When T aborts, find active transactions that **read a value written by T** (read-from in history):
- isolation READ_UNCOMMITTED: no cascade (it is the dirty-read anomaly the student should see — G1a);
- otherwise (typically BASIC_2PL): abort them too with reason `cascading abort` (recursively).
- If such a reader already **committed**, the execution is **non-recoverable**: emit a warning event and
  set the recoverability class accordingly.

### 6.3 Restart
If `restartAborted` and `restartCount < maxRestarts`: in the same step as the abort, append the
transaction's full operation list to the end of the issue order and reset the run: status ACTIVE,
`restart_count + 1`, `next_op_seq = 1`, `abort_reason` cleared, original `start_ts` kept (starvation
guard, §5). Emit a `STATUS_CHANGE` event ("T3 restarted (restart 1) …"). Sample execution 9 shows this.
If the limit is reached the run stays ABORTED.

### 6.4 Recoverability class of the executed schedule (reported in analysis)
- **Strict**: no transaction reads or overwrites an item written by an uncommitted transaction.
- **ACA** (avoids cascading aborts): transactions only read committed data.
- **Recoverable**: if T reads from U, U commits before T commits.
- **Non-recoverable** otherwise.

## 7. Static analysis of the issued schedule (US-B6)
Treat the schedule as if executed with no concurrency control: build the precedence (conflict) graph
over all transactions (conflicting pairs: same item, different transactions, at least one write;
SCAN conflicts with writes/inserts/deletes of matching rows). Report: acyclic? cycles, equivalent
serial order (topological sort, ties by label). Optionally (stretch): view-serializability by brute force
for ≤ 6 transactions (shows view- but not conflict-serializable schedules with blind writes).

## 8. Final analysis (US-C6)

Built from the **history** of the finished execution (committed transactions only, plus aborted ones for G1a):

1. **Direct Serialization Graph** (Adya): nodes = committed transactions; edges
   - `WW` Ti → Tj: Tj installed the next version of an item after Ti's version;
   - `WR` Ti → Tj: Tj read a version installed by Ti;
   - `RW` (anti-dependency) Ti → Tj: Ti read a version and Tj installed the next version of that item;
     predicate-based RW when Tj's write changes the set of rows matching Ti's predicate.
2. **Verdict:** `is_serializable = DSG acyclic` (for locking modes this equals conflict-serializability).
   If acyclic, return a serial order (topological, ties by label).
3. **Anomalies (Adya phenomena)** — report the most specific per cycle/occurrence:

| Code | Definition | Classic name shown in UI |
|---|---|---|
| G0 | cycle of WW edges only | Dirty write |
| G1A | committed Tj read a version written by a transaction that aborted | Dirty read (aborted) |
| G1B | committed Tj read a non-final version of Ti (Ti wrote the item again later) | Dirty read (intermediate) |
| G1C | cycle of WW/WR edges | Circular information flow |
| G_SINGLE | cycle with exactly one RW edge | **Lost update** if both txns read the same version of x and both wrote x; otherwise **Non-repeatable read / read skew** |
| G2_ITEM | cycle with ≥ 2 RW edges, all item-based | **Write skew** |
| G2 | cycle containing a predicate-based RW edge | **Phantom** |

   Each anomaly is persisted as `anomaly` + `anomaly_member` rows (role READER/WRITER).
4. Deadlocks list, recoverability class (§6.4), 2PL/strictness violation flags (§3.4),
   metrics: commits, aborts (by reason), total wait steps, throughput = commits / steps.

## 9. Determinism checklist
- Never iterate a `HashMap`/`HashSet` to produce output; use `TreeMap`/`LinkedHashMap` or sort.
- No `System.currentTimeMillis`, `LocalDateTime.now`, `Random`, `UUID.randomUUID` in the engine.
- `Engine.replay(def, cfg, n)` must equal applying `step` n times — property test.
- Engine version string (`dbsim.engine.version`) is stored in every execution; bump it when semantics change.

## 10. Golden scenarios (acceptance tests + seeded templates)

Notation: `R1(A)` = T1 reads A; `W1(A,70)`; `S1(P)` = T1 scans predicate P; `I2(D3)` = insert;
`C1` commit; `A1` abort. All with default policy DETECT_YOUNGEST, `restartAborted=false` unless noted.
Each row below is a **JUnit parameterized test** asserting final status of each transaction, final
values, `is_serializable`, and anomaly codes. The same scenarios are seeded as public templates.

### G-1 Lost update — A=100; schedule `R1(A) R2(A) W1(A,70) W2(A,50) C1 C2`
| Mode / isolation | Expected |
|---|---|
| STRICT_2PL / SERIALIZABLE | Both hold S(A); W1 waits for upgrade, W2 waits for upgrade ⇒ **conversion deadlock**; victim T2 (youngest); T1 writes, commits. A=70. Serializable. |
| STRICT_2PL / READ_COMMITTED | S locks are short ⇒ W1 gets X; W2 waits; C1 releases ⇒ W2 writes. Both commit. A=50. **Not serializable, G_SINGLE "Lost update"**. |
| MVCC_SI / READ_COMMITTED | W2 waits on T1's uncommitted version; C1 ⇒ T2 proceeds. A=50. **G_SINGLE Lost update**. |
| MVCC_SI / SNAPSHOT | W2 waits; C1 ⇒ T2 aborted (serialization failure). A=70. Serializable. |

### G-2 Dirty read — A=100; `W1(A,200) R2(A) A1 C2`
| STRICT_2PL / READ_UNCOMMITTED | R2 reads 200 without a lock; A1 restores 100; T2 commits. **G1A**. |
| STRICT_2PL / READ_COMMITTED | R2 waits for X(A); A1 ⇒ R2 reads 100. No anomaly. |
| MVCC_SI / READ_UNCOMMITTED | R2 reads uncommitted 200. **G1A**. |
| MVCC_SI / READ_COMMITTED | R2 reads 100 immediately (no blocking). No anomaly. |

### G-3 Non-repeatable read — A=100; `R1(A) W2(A,50) C2 R1(A) C1`
| STRICT_2PL / READ_COMMITTED | Second R1 reads 50. **G_SINGLE "Non-repeatable read"**. |
| STRICT_2PL / REPEATABLE_READ | W2 waits until C1; T1 reads 100 twice; then T2 writes, commits. Serializable. |
| MVCC_SI / READ_COMMITTED | Second R1 reads 50. **G_SINGLE**. |
| MVCC_SI / SNAPSHOT | T1 reads 100 twice, never blocks. Serializable. |

### G-4 Phantom — D1={shift:1,on_call:true}, D2={shift:1,on_call:true}, D3=null; P = shift=1 ∧ on_call; `S1(P) I2(D3,{shift:1,on_call:true}) C2 S1(P) C1`
| STRICT_2PL / REPEATABLE_READ | No predicate lock ⇒ insert proceeds; second scan returns 3 rows. **G2 Phantom**. |
| STRICT_2PL / SERIALIZABLE | I2 waits on the predicate lock until C1; both scans return 2 rows. Serializable. |
| MVCC_SI / SNAPSHOT | Second scan sees the snapshot (2 rows). Serializable. |

### G-5 Write skew (doctors on call) — D1, D2 as above; `S1(P) S2(P) W1(D1,{shift:1,on_call:false}) W2(D2,{shift:1,on_call:false}) C1 C2`
| MVCC_SI / SNAPSHOT | No WW conflict (different rows) ⇒ both commit; nobody on call. **G2_ITEM Write skew**. |
| MVCC_SSI / SERIALIZABLE | W2 creates the dangerous structure ⇒ T2 aborted (SSI). Serializable. |
| STRICT_2PL / SERIALIZABLE | W1 waits for S(D1) held by T2; W2 waits for S(D2) held by T1 ⇒ deadlock; victim T2. Serializable. |

### G-6 Classic deadlock — A=0, B=0; `W1(A,1) W2(B,2) W1(B,1) W2(A,2) C1 C2`
| STRICT_2PL / SERIALIZABLE, DETECT_YOUNGEST | Cycle T1→T2→T1 at W2(A); victim T2; T1 commits. A=1, B=1. |
| STRICT_2PL, WAIT_DIE | W1(B): T1 older ⇒ waits. W2(A): T2 younger ⇒ dies. T1 gets B, commits. |
| STRICT_2PL, WOUND_WAIT | W1(B): T1 older ⇒ wounds T2 (aborted), gets B; T1 commits. |
| STRICT_2PL, TIMEOUT (timeoutSteps=2) | Both block; after idle steps the first waiter exceeding the timeout (T1, blocked earlier) is aborted; T2 commits. |
| MVCC_SI / SNAPSHOT | Writers wait on each other's uncommitted versions ⇒ deadlock; victim T2. |
| restartAborted=true variant | Victim T2 is restarted after T1 commits and then commits. A=2, B=2. |

### G-7 Cascading abort — A=100, B=100; T1: `W(A,1) W(B,1) ABORT`, T2: `R(A) C`; `W1(A) W1(B) R2(A) A1 C2`
| BASIC_2PL / SERIALIZABLE | After W1(B) T1 reached its lock point ⇒ releases A, B. R2 reads 1 (dirty). A1 ⇒ T2 **cascading abort**. Final A=100. |
| STRICT_2PL / SERIALIZABLE | R2 waits; A1 releases ⇒ R2 reads 100; T2 commits. Recoverability: strict. |

### G-8 2PL violation (explicit locks) — A=100, B=100
T1: `LOCK_X(A) W(A,50) UNLOCK(A) LOCK_X(B) W(B,150) UNLOCK(B) C`, T2: `LOCK_S(A) R(A) LOCK_S(B) R(B) UNLOCK(A) UNLOCK(B) C`,
schedule: T1 ops 1–3, then T2 ops 1–7, then T1 ops 4–7 (BASIC_2PL / SERIALIZABLE).
Expected: warning `2PL violated by T1`; T2 sees A=50, B=100 (inconsistent sum); **not serializable**
(G_SINGLE read skew).

Additional engine tests (unit level): lock compatibility matrix; FIFO grant order; upgrade priority;
short S release at RC; undo on abort; MVCC visibility table; first-updater-wins at RC vs SI; SSI flag
logic; WFG cycle rotation; each policy's victim choice; restart ordering; maxSteps ⇒ FAILED;
replay = repeated step (property test with random small schedules).

## 11. Sample-data acceptance tests

`docs/database/02_insert_data.sql` contains executions produced by these rules (see `03-database.md §6`).
Write `SampleExecutionsTest`: build each simulation 1–8 from the sample data (as `SimulationDef`), run
the configuration of each sample execution, and assert the same final run statuses, abort reasons,
commit timestamps, deadlocks (members, victim, step), anomalies (phenomenon, members), versions and
`is_serializable`. For executions 1, 2, 6, 8 and 9 also compare the event sequence (type, transaction,
step, lock action, operation outcome — not the message text). Execution 9 stops after step 6 (PAUSED).

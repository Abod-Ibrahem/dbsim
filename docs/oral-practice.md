# Oral discussion: practice guide (issue #30)

Use this to practise together. The goal is that each of us can explain every part of the app,
also the parts the other one wrote.

## 1. Demo (about 5 minutes)

Before: start PostgreSQL, run `.\mvnw javafx:run`, and log in as `omar.saleh@stu.dbsim.ps`
(password `Dbsim2026!`).

| # | Do | Say |
|---|---|---|
| 1 | Templates → select **Lost update** → **View** | Two transactions read A = 100; T1 writes 70, T2 writes 50. |
| 2 | **Run** → Strict 2PL, Serializable, Detect → **Next step** six times | Both get S(A). Both want to upgrade to X(A), each waits for the other: a conversion deadlock. The graph shows the cycle; T2 is younger, so it is aborted. A = 70, serializable. |
| 3 | Templates → **Run** Lost update → MVCC, Snapshot → **Run to end** | No locks. T1 writes a new version; T2 waits for it. When T1 commits, T2 is aborted (first updater wins). A = 70, serializable. Show the versions table. |
| 4 | Templates → **Run** Lost update → Strict 2PL, Read Committed → **Run to end** | S locks are released right after the read, so both commit. A = 50: T1's write is lost. The app says "Not serializable, lost update" and shows the cycle T1 → T2 → T1 in the conflict graph. |
| 5 | **Runs** → select the MVCC run and the Read Committed run → **Compare** | Bold lines differ: aborts, waits, anomalies, serializable. |
| 6 | Select one run → **PDF** | JasperReports, from the view `v_execution_summary` and four subreports. |
| 7 | **Database** → Triggers → **Try to change its events** | The trigger `execution_event_append_only` rejects the UPDATE; the app shows its message and rolls back. |

If there is time: **Classic deadlock** with Wait-Die (T2 dies) and with Wound-Wait (T1 wounds T2,
done in 4 steps instead of 6).

## 2. Walk-throughs

### Qusay → Abdalkareem: the JDBC code

Open these files in this order and explain each point.

1. [`db/Database.java`](../src/main/java/edu/najah/dbsim/db/Database.java): one method opens a
   `Connection` with the settings from `db.properties`; the app connects as `dbsim_app`.
2. [`service/RunSession.java`](../src/main/java/edu/najah/dbsim/service/RunSession.java), `step()`:
   the engine runs one operation, then `setAutoCommit(false)`, save, `commit()`. On any error:
   `rollback()` and the engine is replayed to the step before, so the user can try again.
3. [`service/RunWriter.java`](../src/main/java/edu/najah/dbsim/service/RunWriter.java):
   - `createRun`: `INSERT ... RETURNING execution_id`, read with a `ResultSet`;
   - `saveRun`: the `UPDATE ... WHERE current_step = ?` check, so a step cannot be saved twice;
   - casts such as `?::concurrency_mode` for PostgreSQL enum types;
   - a deadlock and its members in the same transaction, because `deadlock_victim_check` is
     checked at commit.
4. [`service/RunQueries.java`](../src/main/java/edu/najah/dbsim/service/RunQueries.java): reading the
   view `v_execution_summary` and the details of a run with `PreparedStatement`; why the user's id is a
   parameter and never part of the SQL text (SQL injection).
5. [`service/DatabaseTools.java`](../src/main/java/edu/najah/dbsim/service/DatabaseTools.java): calling
   a function with `SELECT fn_audit_health_score(?)`, and the trigger test that always rolls back.
6. [`service/Errors.java`](../src/main/java/edu/najah/dbsim/service/Errors.java): how a
   `SQLException` from a trigger becomes a readable message.

### Abdalkareem → Qusay: serializability and recoverability

1. [`engine/Analyzer.java`](../src/main/java/edu/najah/dbsim/engine/Analyzer.java):
   - the history of a run: every read and write, with its step and transaction;
   - `findConflicts`: an edge T1 → T2 for WW, WR and RW conflicts on the same item, only between
     committed transactions;
   - `serialOrder`: repeatedly take out a transaction that nothing points to; if all are taken out the
     graph has no cycle, and the order is an equivalent serial schedule;
   - `findCycles` and the names of the anomalies (lost update, non-repeatable read, read skew, write
     skew); `findDirtyReads` for G1a and G1b;
   - `recoverability`: strict, cascadeless, recoverable or non-recoverable.
2. Work two examples on paper and check them in the app:
   - Lost update at 2PL Read Committed: why the edges are T2 → T1 (RW on A) and T1 → T2 (WW on A).
   - Sample run 4 ("Dirty read", 2PL Read Uncommitted): why it is non-recoverable.

## 3. Practice questions

Ask each other these, swapping roles. The short answers are here to check yourselves.

**Database and SQL**

- *Why does the app connect as `dbsim_app` and not as `postgres`?* It only needs to read and write
  rows and call functions. If its password leaked, nobody could drop tables or read other databases.
- *Where do you use a view, a function and a trigger?* See report §6. Views: Runs screen, compare,
  both PDFs. Functions: throughput inside the view, both on the Database screen. Triggers: every save,
  and the Database screen shows one rejecting a change.
- *Why is `deadlock_victim_check` deferred?* A deadlock row is inserted before its members; the rule
  "the victim is a member" can only hold once the members exist, so it is checked at commit.

**JDBC and JPA**

- *Why JDBC for saving runs and JPA for simulations?* A step writes many rows to many tables in one
  transaction, with PostgreSQL casts and `RETURNING`; JDBC keeps that clear and fast. Simulations are
  an object tree (items, transactions, operations) that is loaded and saved as a whole, which JPA's
  cascades do well.
- *What happens if saving a step fails halfway?* `rollback()` undoes every row of that step, and the
  engine is replayed to the step before. Nothing half-saved remains.
- *How are PostgreSQL enums mapped in JPA?* `@Enumerated(EnumType.STRING)` with
  `@JdbcTypeCode(SqlTypes.NAMED_ENUM)`; the Java names equal the database labels.
- *How is a composite key mapped?* `transaction_run` uses `@EmbeddedId` with `TransactionRunId`
  (execution id, transaction id).

**Concurrency**

- *What makes 2PL "strict"?* X locks are kept until commit or abort, so nobody reads or overwrites
  uncommitted data, and every schedule is strict (no cascading aborts).
- *How do the isolation levels differ under 2PL?* How long S locks are kept: to the end
  (Serializable), released after the read (Read Committed), not taken (Read Uncommitted).
- *Why can't REPEATABLE READ be chosen under 2PL?* Without predicate operations (SCAN), it behaves
  exactly like Serializable.
- *How is a deadlock found and who is aborted?* After each step the wait-for graph is built; a cycle
  is a deadlock; the youngest transaction in the cycle (latest start) is aborted
  ([`Engine.handleWaiting`](../src/main/java/edu/najah/dbsim/engine/Engine.java)).
- *Wait-Die and Wound-Wait?* Both compare start times. Wait-Die: older waits, younger dies.
  Wound-Wait: older wounds (aborts) younger, younger waits. Neither can deadlock, because waits only
  go in one direction of age ([`TwoPhaseLocking.acquire`](../src/main/java/edu/najah/dbsim/engine/TwoPhaseLocking.java)).
- *Why does Lost update under MVCC Snapshot abort T2?* First updater wins: T1 wrote A first and
  committed after T2's snapshot was taken, so T2's write would overwrite a value T2 never saw.
- *Can a serializable run still have an anomaly?* Yes. The conflict graph only has committed
  transactions, so a read of a write that was later aborted (dirty read, G1a) adds no edge. Sample
  run 4 ("Dirty read", 2PL Read Uncommitted) is serializable, has a dirty read, and is non-recoverable.
- *Strict vs cascadeless vs recoverable?* See report §9: strict forbids reading and overwriting
  uncommitted data; cascadeless forbids only reading it; recoverable allows reading it but commits the
  reader only after the writer committed.

**Design and testing**

- *Why is the engine plain Java with no database code?* It can be tested quickly and alone, and
  replayed to any step; the service saves what it produces.
- *How do you know the engine is right?* 277 tests: the golden scenarios in every mode, 1,500 random
  schedules that must finish and release every lock, and the 12 sample runs of the database re-run
  and compared with what is saved. See `docs/test-results.md`.
- *What did you leave out and why?* Report §11: dump upload and auditing, Basic 2PL and explicit
  locks, SCAN/INSERT/DELETE, SSI, timeouts and restarts, to finish on time.

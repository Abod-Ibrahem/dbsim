# DBSim: a simulator of concurrent database transactions

**Database course project, An-Najah National University, 2026**
**Instructor:** Dr. Sufyan Samara
**Students:** Abdalkareem Ibrahem, Qusay Al Taslaq

---

## 1. Introduction

When several transactions use a database at the same time, the database must keep the data correct.
It does this with locks or with versions, and the result depends on the isolation level. These ideas
are hard to see in a real database, because everything happens inside the server and very fast.

DBSim is a Java desktop application that makes them visible. The user writes a small schedule, such as
"T1 reads A, T2 reads A, T1 writes A, T2 writes A", and runs it step by step under Strict Two-Phase
Locking (2PL) or Multiversion Concurrency Control (MVCC). At each step the app shows the locks, the
waiting transactions, the versions of each item, and deadlocks as a graph. At the end it says whether
the result is serializable, names the anomalies (such as a lost update), and says how recoverable the
schedule is. Every step is saved in PostgreSQL, so runs can be opened later, compared and printed as
PDF reports.

The database was designed and submitted earlier in the course (conceptual design, business rules,
referential integrity schema, DDL and sample data). This report describes the application built on top
of it, and how it uses JDBC, JPA, views, functions, triggers and JasperReports.

## 2. Course requirements

| Requirement | Where it is in DBSim |
|---|---|
| Conceptual design (Crow's Foot and UML), business rules, referential integrity schema | `docs/reference/`, submitted earlier; unchanged |
| DDL with all constraints, at least 5 rows per table | `docs/database/01_create_tables.sql`, `02_insert_data.sql`, submitted earlier |
| Application with an interactive GUI in Java | JavaFX desktop app with 13 screens (section 7) |
| JDBC | Saving every step of a run in one transaction, reading runs, the Database screen (section 5) |
| JPA | Users, simulations, runs and audits as entities used through `EntityManager` (section 4) |
| Views | `v_execution_summary`, `v_audit_report`, `v_finding_detail`: used by screens and reports (section 6) |
| Functions | `fn_execution_throughput`, `fn_audit_health_score`: used in views and called from the app (section 6) |
| Triggers | Checked on every save; a trigger rejection is shown on purpose on the Database screen (section 6) |
| JasperReports | A PDF report of a run and of an audit (section 8) |
| Dedicated database user | The app connects as `dbsim_app`, not as `postgres` (section 3) |

## 3. Architecture

DBSim has two tiers: the JavaFX application and the PostgreSQL database. It is one Maven project
(Java 21) with five packages.

| Package | Classes | What it does |
|---|---|---|
| `ui` | 21 classes, 13 FXML screens | Screens and their controllers. Slow work runs on a background thread so the window never freezes. |
| `service` | 20 | What the screens ask for: log in, save a simulation, start and step a run, list runs, reports. Also checks who may see what. |
| `engine` | 25 | The concurrency simulator. Plain Java with no database code, so it can be tested on its own. |
| `model` | 28 | JPA entities and the enums that match the PostgreSQL enum types. |
| `db` | 4 | Reads the connection settings, opens JDBC connections and the JPA `EntityManagerFactory`. |

The app connects as its own database user, `dbsim_app`, created by `05_create_app_user.sql`. It may
only read and change the rows of the `dbsim` schema and call its functions; it cannot drop or create
tables. The password is in a local file, `db.properties`, which Git ignores.

Libraries: JavaFX 21, Hibernate 7 (JPA), the PostgreSQL JDBC driver, JasperReports 7, a BCrypt
library for passwords, and JUnit for the tests. There is no Spring: JDBC and JPA are used directly.

## 4. JPA

Users, simulations (with their data items, transactions and operations), runs, transaction runs,
audits, audit rules and findings are JPA entities in the `model` package. They are mapped onto the
existing tables; Hibernate does not create or change the schema.

Mappings worth noting:

- **PostgreSQL enum types** such as `user_role` and `concurrency_mode` are mapped with
  `@Enumerated(EnumType.STRING)` and `@JdbcTypeCode(SqlTypes.NAMED_ENUM)`. The Java constants have the
  same names as the database labels.
- **jsonb columns** (the value an operation writes, and the initial value of a data item) are mapped
  with `@JdbcTypeCode(SqlTypes.JSON)`.
- **Composite keys**: `transaction_run` has the key (execution, transaction), mapped with an
  `@EmbeddedId` class, `TransactionRunId`.
- **Relationships**: a simulation owns its data items and transactions with
  `@OneToMany(cascade = ALL, orphanRemoval = true)`, so saving a simulation from the editor saves
  everything in one transaction. Many-to-one links, such as the owner of a simulation, are lazy.

The services use `EntityManager` directly. A small class, `Jpa`, opens an `EntityManager`, begins a
transaction, runs the work, and commits; if anything fails, it rolls back. Examples:

- `AuthService` finds a user with the JPQL query `SELECT u FROM AppUser u WHERE u.email = :email` and
  registers a user with `em.persist`. Passwords are stored as BCrypt hashes.
- `SimulationService` lists simulations with JPQL constructor queries that return small records for
  the tables, copies a template into a new private simulation, and deletes with a JPQL `DELETE`.
- `RunService` and `AuditService` load single rows with `em.find`, and change the status of a finding.

## 5. JDBC

Saving a run is the part with the most writes, so it uses JDBC directly with `Connection`,
`PreparedStatement` and `ResultSet`.

**One step is one transaction.** When the user presses **Next step**, the engine runs one operation.
Then `RunSession` opens a connection, calls `setAutoCommit(false)`, and `RunWriter` saves everything
the step changed:

- the run's current step and status, and at the end whether it is serializable;
- the status of each transaction;
- the new versions of the items (MVCC);
- the events of the step (for example "T1 waits for X(B) held by T2") and the lock events;
- the edges of the wait-for graph, and any deadlock with its members;
- at the end of the run, the conflict edges (WW, WR, RW) and the anomalies with their members.

If every statement succeeds, the step is committed. If any fails, the whole step is rolled back and the
engine goes back to the step before, so the user can try again and nothing half-saved stays behind.
This matters for the database's deferred trigger `deadlock_victim_check`: a deadlock and its members
must be inserted in the same transaction, and the trigger checks them at commit.

**Two windows cannot save the same step twice.** The update of the run is
`UPDATE execution SET current_step = ? ... WHERE execution_id = ? AND current_step = ?`. If another
window already saved that step, no row changes and the step is refused.

**Reading.** `RunQueries` reads the list of runs from the view `v_execution_summary` and the details of
a run (transactions, events, deadlocks, anomalies) with prepared statements. All values from the user
are passed as parameters, never put into the SQL text.

**Continuing a run.** A saved run that is not finished can be opened again. The app reads how many
steps were done and replays the engine up to that step. The engine is deterministic, so the replayed
state is the same as before.

## 6. Views, functions and triggers

The database has 3 views, 2 functions and 11 triggers (`03_functions_triggers_views.sql`). The app
uses all of them.

| Object | How the app uses it |
|---|---|
| `v_execution_summary` | The Runs screen, the compare screen and the run PDF read the counts of each run from it: commits, aborts, waits, deadlocks, anomalies and throughput. |
| `v_audit_report` | The Audits screen and the audit PDF read the score and the number of findings by severity. |
| `v_finding_detail` | The audit screen and the audit PDF read the findings with their rule, explanation and fix. |
| `fn_execution_throughput(run)` | Committed transactions per step. Used inside `v_execution_summary`, and called from the Database screen. |
| `fn_audit_health_score(audit)` | 100 minus the weight of the open findings. Called from the Database screen. |
| `execution_event_append_only` | Saved events may never change. The Database screen tries to change one on purpose and shows the trigger's message. |
| `deadlock_victim_check` | Deferred to commit: a deadlock has at least two members and the victim is one of them. |
| `transaction_run_check`, `operation_check`, `anomaly_member_check` | Check that rows saved by the app belong to the same simulation or run. |
| `finding_rescore`, `audit_finish` | When the user marks a finding as fixed, the trigger recalculates the audit's health score. |

**The Database screen** shows these objects working. It has three tabs:

- **Views:** choose one of the three views and see its rows.
- **Functions:** choose a function and a run or audit number, and call it. The SQL that is sent,
  `SELECT fn_audit_health_score(?)`, is shown under the button.
- **Triggers:** choose a run and press "Try to change its events". The app sends
  `UPDATE execution_event SET message = 'changed' WHERE execution_id = ?` inside a transaction. The
  trigger rejects it, and the app shows the message: "Execution events are append-only (UPDATE not
  allowed)". The transaction is rolled back in any case.

Students see only their own rows on this screen. The app adds the condition "started by me, or of a
simulation I own" to each view query; the admin sees all rows.

## 7. The application

### 7.1 Logging in and roles

A new user registers with a name, email and password (at least 8 characters, a letter and a digit).
There are three roles:

| Role | Can do |
|---|---|
| Student | Use the public templates; create, run and change their own simulations; see their own runs and audits |
| Instructor | Everything a student can, and make a simulation public as a template for the class |
| Admin | Sees every run and audit |

![Login](images/01_login.png)

### 7.2 Templates and the editor

The Templates screen lists the public simulations that the instructor prepared: lost update, dirty
read, non-repeatable read, phantom read, write skew and classic deadlock. A template can be run
directly, or copied with **Use template** to change it.

![Templates](images/02_templates.png)

In the editor the user adds data items with their first value, transactions, and the schedule: the
order in which the operations are sent (READ, WRITE, COMMIT, ABORT). The editor checks the schedule as
it is written, for example that each transaction ends with COMMIT or ABORT, and lists what is still
wrong under the list of transactions.

![Editor](images/03_editor.png)

### 7.3 Running a simulation

**Run** asks how to run it. The dialog offers only combinations that make sense:

| Mode | Isolation levels | Deadlock handling |
|---|---|---|
| Strict 2PL | Serializable, Read Committed, Read Uncommitted | Detect and abort the youngest, Wait-Die, Wound-Wait |
| MVCC | Snapshot, Read Committed | Detect and abort the youngest |

The run screen shows the schedule, the transactions, the lock table (or the versions under MVCC), the
events of each step, and the wait-for graph. **Next step** runs one operation; **Run to end** runs the
rest. Below, "Classic deadlock" under Strict 2PL after four steps: T1 waits for B held by T2, T2 waits
for A held by T1. The cycle is drawn in red and T2, the youngest, is aborted.

![Deadlock](images/04_run_deadlock.png)

Under MVCC the lock table is replaced by the versions of each item: value, writer and whether the
writer has committed.

![MVCC](images/06_run_mvcc.png)

At the end the app shows the analysis: serializable or not (with the equivalent serial order), the
anomalies, the recoverability, what happened to each transaction, the final values and the conflict
graph. Here "Lost update" under 2PL Read Committed: both transactions read A = 100, both commit, and A ends
at 50. T1's write of 70 is lost, and the app reports a lost update and a cycle in the conflict graph.

![Lost update](images/07_run_lost_update.png)

### 7.4 Saved runs and comparing them

The Runs screen lists the saved runs. A run can be opened, continued if it is not finished, printed as
a PDF, or compared with another run of the same simulation.

![Runs](images/08_runs.png)

The compare screen shows two runs side by side; the lines that differ are in bold. Here the same
"Lost update" under MVCC Snapshot (T2 aborted, A = 70, serializable) and under 2PL Read Committed (both
commit, A = 50, lost update).

![Compare](images/09_compare.png)

A saved run shows its transactions, all its events, its deadlocks and its anomalies, read back from
the database.

![Saved run](images/10_saved_run.png)

### 7.5 Audits

The sample data contains audits of a badly designed shop database. The Audits screen lists them with
their health score; an audit lists its findings, each with an explanation and the SQL to fix it. The
owner can mark a finding as acknowledged, fixed or a false positive, and a trigger updates the score.

![Audit](images/12_audit.png)

### 7.6 Database screen

![Views](images/13_database_views.png)

![Functions](images/14_database_functions.png)

![Triggers](images/15_database_triggers.png)

## 8. Reports (JasperReports)

Two PDF reports are made with JasperReports from `.jrxml` files in `src/main/resources/reports`. The
queries are in the report files; the app passes a JDBC connection and the number of the run or audit.

- **Run report** (`run.jrxml` with four subreports): the settings and counts of the run from
  `v_execution_summary`, its recoverability, its transactions, anomalies, deadlocks and all its events.
- **Audit report** (`audit.jrxml` with one subreport): the score and counts from `v_audit_report`, and
  the findings from `v_finding_detail`, grouped by category, with the SQL to fix each one.

The PDF is written to a temporary file and opened in the computer's PDF viewer. A user can only print
runs and audits that they may see.

![Run report](images/16_pdf_run.png)

![Audit report](images/17_pdf_audit.png)

## 9. The concurrency engine

The engine runs one operation per step and is deterministic: the same schedule and settings always
give the same steps.

**Strict 2PL.** A read needs a shared lock (S) and a write an exclusive lock (X) on the item. Locks
are kept until the transaction commits or aborts, so no other transaction can read uncommitted data.
A transaction that cannot get its lock waits in a first-in, first-out queue. A transaction that holds S
and wants X (an upgrade) goes to the front of the queue.

The isolation level changes how long S locks are held:

| Isolation level | Shared locks |
|---|---|
| Serializable | Kept until the end of the transaction |
| Read Committed | Released right after the read |
| Read Uncommitted | Not taken; a read may see uncommitted data |

**MVCC.** Each write creates a new version of the item. A reader sees the newest version that was
committed when its snapshot was taken, so readers never wait. Under Snapshot the snapshot is taken when
the transaction starts; under Read Committed before each operation. Two writers of the same item
follow "first updater wins": the second waits, and when the first commits the second is aborted with a
serialization failure (Snapshot), or goes on (Read Committed).

**Deadlocks.** After each step the engine builds the wait-for graph. If there is a cycle, it aborts the
youngest transaction in the cycle (the one that started last), releases its locks and undoes its
writes. Under 2PL, deadlocks can instead be prevented with timestamps:

- **Wait-Die:** an older transaction may wait for a younger one; a younger one that would wait for an
  older one is aborted.
- **Wound-Wait:** an older transaction aborts ("wounds") a younger one that holds what it needs; a
  younger one waits.

**Serializability.** At the end of a run the analyser builds the conflict graph of the committed
transactions: an edge T1 → T2 for each pair of conflicting operations on the same item (write-write,
write-read or read-write) where T1's operation came first. If the graph has no cycle, the run is
conflict-serializable, and a topological order of the graph is an equivalent serial order.

**Anomalies.** A cycle or a read of uncommitted data is named as an anomaly, using Adya's
classification:

| Anomaly | What happened |
|---|---|
| Dirty write (G0) | Two transactions overwrote each other's uncommitted writes |
| Dirty read (G1a, G1b) | A transaction read a value that was aborted, or not yet final |
| Lost update | Two transactions read the same value and both wrote it; one write is lost |
| Non-repeatable read | A transaction read the same item twice and got two values |
| Read skew | A transaction read two items, one before and one after another transaction changed both |
| Write skew | Two transactions read overlapping data and wrote different items, breaking a rule between them |

**Recoverability.** The analyser also rates the executed schedule, from safest to least safe:

| Class | Condition |
|---|---|
| Strict | No transaction reads or overwrites an item until the last writer of it has ended |
| Cascadeless | No transaction reads uncommitted data |
| Recoverable | A transaction commits only after every transaction it read from has committed |
| Non-recoverable | A transaction commits after reading data of one that later aborts |

Strict 2PL at Serializable always gives strict schedules; Read Uncommitted can give non-recoverable
ones.

## 10. Testing

The project has 277 automated JUnit tests (2,701 lines), run with `mvnw test`:

- **Engine:** every locking and versioning rule; the golden scenarios of the design (lost update,
  dirty read, non-repeatable read, deadlock) as parameterised tests; 1,500 random schedules in every
  mode, each of which must finish with all locks released; replaying a run gives the same state.
- **Database:** each of the 12 sample runs in the database is run again by the engine and compared
  with what was saved: same steps, events, wait-for edges, deadlocks, anomalies and final values.
- **Services:** registering and logging in, saving simulations, who may see what, saving a step and
  rolling it back when it fails, both reports for every sample run and audit, and the Database screen's
  views, functions and trigger.
- **Screens:** the parts of the screens that compute what to show (compare lines, the deadlock graph,
  the editor's checks).

Besides the automated tests, "Lost update" and "Classic deadlock" were run in all 11 supported
combinations of mode, isolation level and deadlock handling through the app's screens, and each role
was tried with the sample accounts. All results were as expected. The full table is in
`docs/test-results.md`; a summary:

| Lost update (A = 100, T1 writes 70, T2 writes 50) | Result |
|---|---|
| 2PL Serializable | Conversion deadlock, T2 aborted, A = 70, serializable |
| 2PL Read Committed | Both commit, A = 50, lost update |
| MVCC Snapshot | T2 aborted (serialization failure), A = 70, serializable |
| MVCC Read Committed | Both commit, A = 50, lost update |

| Classic deadlock (W1(A) W2(B) W1(B) W2(A)) | Result |
|---|---|
| 2PL, detection | Cycle T1 → T2 → T1, T2 aborted, T1 commits, A = 1, B = 1 |
| 2PL, Wait-Die | T1 (older) waits for B; T2 (younger) dies when it asks for A |
| 2PL, Wound-Wait | T1 (older) wounds T2 when it asks for B; done in 4 steps instead of 6 |
| MVCC Snapshot | Writers wait for each other's versions, deadlock, T2 aborted |

## 11. What was left out

To finish on time, some features of the submitted design were left out; the tables for them exist
but the app does not fill them:

- Uploading and auditing a new database dump. The app shows the sample audits only.
- Basic 2PL and explicit LOCK and UNLOCK operations; predicate operations (SCAN, INSERT, DELETE), and
  so phantoms; Serializable Snapshot Isolation; lock timeouts; restarting aborted transactions.

The templates "Phantom read" and "Write skew: doctors on call" use SCAN, so they can be opened and
their saved runs viewed and compared, but they cannot be run.

## 12. Who did what

| Part | Abdalkareem Ibrahem | Qusay Al Taslaq |
|---|---|---|
| Start | Java project, log in and register, JPA classes for users and simulations | Database connection and user, JPA classes for runs and audits |
| Simulations | Simulation list and editor | Saved runs and audit screens |
| Strict 2PL | Step-by-step screen, deadlock drawing | Engine, saving each step with JDBC |
| More concurrency | Versions list, compare screen, serializability and anomalies, recoverability | MVCC, isolation levels, Wait-Die and Wound-Wait |
| Reports and database | Run PDF | Audit PDF, Database screen (views, functions, triggers) |
| Finish | Testing, report | Testing, report |

## 13. How to run it

The README in the repository explains the setup: create the database `dbsim_design` in pgAdmin, run the
SQL files 01 to 05 from `docs/database`, give `dbsim_app` a password, write it in `db.properties`, and
start the app with `mvnw javafx:run`. The sample accounts use the password `Dbsim2026!`:
`omar.saleh@stu.dbsim.ps` (student), `rana.haddad@dbsim.ps` (instructor) and `admin@dbsim.ps` (admin).

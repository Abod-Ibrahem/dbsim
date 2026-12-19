# Reference — Conceptual design and business rules

The editable conceptual designs are `ERD_CrowsFoot.drawio` and `ERD_UML.drawio`. The logical design is
`Referential_Integrity_Schema.drawio` + `docs/database/01_create_tables.sql`; `docs/03-database.md`
explains the mapping. Surrogate identifiers in the current UML use the Integer domain, matching the
integer identity columns of the SQL schema. The PNG previews were exported from the earlier
conceptual design; use the editable Draw.io files for the latest version.
Rule IDs (BR-xx) are referenced from code comments, tests and other docs.

## 1. Business rules

### Users and access

| ID | Rule | Shown in the design as |
|---|---|---|
| BR-01 | Each user is identified by a unique user ID and must register with an email address that no other user has. | USER: PK user_id, U1 email |
| BR-02 | Each user has exactly one role: Student, Instructor or Admin. | USER.role (UserRole) |
| BR-03 | A password is never stored in plain text; only a salted password hash is stored. | USER.password_hash |
| BR-04 | A user may create many simulations. Each simulation is created by exactly one user, who is its owner. | R01 (1:M) |
| BR-05 | A user may start many executions. Each execution is started by exactly one user. | R08 (1:M) |
| BR-06 | A user may request many database audits. Each audit is requested by exactly one user. | R26 (1:M) |
| BR-07 | A user may view and run a simulation only if they own it or it is marked public. Only the owner (or an Admin) may edit or delete it. | Constraint (authorization) |
| BR-08 | A user may see only the audits, uploaded files and findings that belong to their own audits. An Admin may see all of them. | Constraint (authorization) |

### Simulation design

| ID | Rule | Shown in the design as |
|---|---|---|
| BR-09 | A simulation must define at least one data item. Each data item belongs to exactly one simulation. | R03 (1:M, mandatory) |
| BR-10 | The key of a data item (for example A, B or D1) is unique within its simulation; the same key may appear in other simulations. | DATA_ITEM: U1 (simulation_id, item_key) |
| BR-11 | Each data item has an initial value, which is either a single value or a small row of named attributes (needed for predicate reads). | DATA_ITEM.initial_value |
| BR-12 | A simulation must contain at least one transaction. Each transaction belongs to exactly one simulation. The editor warns when a simulation has fewer than two transactions, because no concurrency can occur. | R04 (1:M, mandatory) |
| BR-13 | The label of a transaction (T1, T2 ...) is unique within its simulation. | SIM_TRANSACTION: U1 (simulation_id, label) |
| BR-14 | A transaction consists of one or more operations. Each operation belongs to exactly one transaction. | R05 (1:M, mandatory) |
| BR-15 | Operations of a transaction are numbered 1, 2, 3 ... without gaps; the number is unique within the transaction. | OPERATION: U1 (transaction_id, seq_in_txn) |
| BR-16 | Each operation has exactly one position in the global schedule of its simulation. Positions are unique within the simulation, start at 1 and have no gaps. | OPERATION.schedule_position + Constraint |
| BR-17 | The schedule must respect the order inside each transaction: if operation a comes before operation b in a transaction, a also comes before b in the schedule. | Constraint |
| BR-18 | The type of an operation is one of READ, WRITE, SCAN, INSERT, DELETE, COMMIT, ABORT, LOCK_S, LOCK_X or UNLOCK. | OPERATION.op_type (OpType) |
| BR-19 | An operation accesses at most one data item: READ, WRITE, INSERT, DELETE, LOCK_S, LOCK_X and UNLOCK access exactly one; SCAN uses a predicate instead; COMMIT and ABORT access none. A data item may be accessed by many operations. | R06 (1:M, optional) + Constraint |
| BR-20 | WRITE and INSERT operations must carry a value; a SCAN must carry a predicate; no other operation type may carry either. | Constraint (CHECK) |
| BR-21 | The data item accessed by an operation must belong to the same simulation as the operation's transaction. | Constraint |
| BR-22 | Every transaction ends with exactly one COMMIT or ABORT, and it is its last operation. | Constraint |
| BR-23 | Explicit lock operations (LOCK_S, LOCK_X, UNLOCK) are allowed only when the simulation is executed under a lock-based mode; an MVCC execution rejects them. | Constraint |
| BR-24 | A simulation may be derived from one other simulation (a what-if copy); a simulation may have many derived simulations. A simulation can never be derived from itself, directly or indirectly. | R02 (unary 1:M) + Constraint |

### Execution engine

| ID | Rule | Shown in the design as |
|---|---|---|
| BR-25 | A simulation may be run many times, or never. Each execution runs exactly one simulation. | R07 (1:M, optional) |
| BR-26 | Each execution uses exactly one concurrency mode (BASIC_2PL, STRICT_2PL, MVCC_SI or MVCC_SSI), one isolation level and one deadlock policy, and records the engine version, so that the same input always gives the same result. | EXECUTION attributes |
| BR-27 | SNAPSHOT isolation is allowed only under an MVCC mode. SERIALIZABLE under MVCC requires MVCC_SSI. | Constraint (CHECK) |
| BR-28 | The status of an execution follows the lifecycle CREATED → RUNNING ↔ PAUSED; RUNNING may become BLOCKED or DEADLOCKED and return to RUNNING; the run ends as COMPLETED or FAILED. finished_at is set only for a finished execution and is never earlier than started_at. | EXECUTION.status + Constraint |
| BR-29 | current_step starts at 0 and increases by exactly one for each executed step. History is never rewritten: resetting an execution creates a new execution. | EXECUTION.current_step |
| BR-30 | Each transaction of the simulation has exactly one transaction run in each execution of that simulation. An execution has one or more runs; a transaction may have many runs (one per execution). A run is identified by the pair (execution, transaction). | R09, R10 (M:N resolved by TRANSACTION_RUN) |
| BR-31 | The status of a run is ACTIVE, BLOCKED, COMMITTED or ABORTED. COMMITTED and ABORTED are final; a run can never be both. commit_ts has a value only for a committed run. | TRANSACTION_RUN.status + Constraint |
| BR-32 | When restart_aborted is enabled, an aborted run is restarted: it keeps its identity and its restart_count increases by one. | TRANSACTION_RUN.restart_count |
| BR-33 | start_ts and commit_ts are logical timestamps (step numbers), never wall-clock time, so executions are deterministic. | TRANSACTION_RUN attributes |
| BR-34 | An execution records zero or more events. Each event belongs to exactly one execution and is identified by its step number and its order within the step (weak entity). | R11 (identifying 1:M) |
| BR-35 | An event concerns at most one transaction run; system events such as 'deadlock detected' concern none. The run must belong to the same execution as the event. | R12 (1:M, optional) |
| BR-36 | Events are append-only: once recorded they are never changed or deleted while their execution exists. | Constraint |
| BR-37 | An event is at most one of two subtypes: an operation event (event_type = OPERATION) or a lock event (event_type = LOCK). Other events have no subtype (partial, disjoint specialization). | EXECUTION_EVENT specialization |
| BR-38 | Each operation event records one attempt to execute exactly one operation. An operation may be attempted many times (for example blocked, then retried, or in several executions). | R13 (1:M) |
| BR-39 | The outcome of an operation event is EXECUTED, BLOCKED or REJECTED. A read executed under MVCC records the single version it read; a version may be read by many operation events. | R14 (1:M, optional) |
| BR-40 | Each lock event concerns exactly one data item; a data item may appear in many lock events. Its lock mode is S or X and its action is REQUEST, GRANT, WAIT, UPGRADE or RELEASE. | R15 (1:M) |
| BR-41 | Lock compatibility: a shared (S) lock is compatible only with other S locks; an exclusive (X) lock is compatible with no lock. An S→X upgrade is granted only when the requester is the only holder. | Constraint (engine) |
| BR-42 | Under Strict 2PL, a transaction acquires no lock after it releases any lock, and X locks are released only at COMMIT or ABORT. | Constraint (engine) |
| BR-43 | Waiting transactions are woken in first-come-first-served order, ties broken by transaction label, so that the execution is deterministic. | LOCK_EVENT.queue_position |
| BR-44 | A data item may have many MVCC versions; each version belongs to exactly one data item. Version numbers are unique and increasing per data item within one execution. | R16 (1:M), DATA_VERSION: U1 |
| BR-45 | Each version is created by exactly one transaction run; a run may create many versions. | R17 (1:M) |
| BR-46 | A version becomes visible to other transactions only after its creator commits (commit_ts set). Versions created by aborted runs are never visible. A reader sees its own writes, otherwise the newest version committed at or before its start_ts. | Constraint (engine) |
| BR-47 | The initial value of a data item is stored on the data item itself; versions are created only by writes. | DATA_ITEM.initial_value |

### Analysis results

| ID | Rule | Shown in the design as |
|---|---|---|
| BR-48 | A dependency edge goes from exactly one source run to exactly one target run; a run may be the source or target of many edges. Both runs belong to the same execution, and a run never depends on itself. | R18, R19 + shared execution_id |
| BR-49 | The type of an edge is WAIT_FOR (locking) or a conflict edge WR, WW or RW. An edge refers to at most one data item: the item waited for or conflicted on; predicate (SCAN) conflicts refer to none. | R20 (1:M, optional) |
| BR-50 | A wait-for edge is active from detected_step until resolved_step; a wait-for edge with no resolved_step is still active. | DEPENDENCY_EDGE attributes |
| BR-51 | A deadlock is formed by at least two transaction runs; a run may take part in many deadlocks (for example after a restart). The order of the runs in the cycle is recorded. | R21, R22 (M:N resolved by DEADLOCK_MEMBER) |
| BR-52 | A deadlock has at most one victim, and the victim must be one of its members. A run may be the victim of many deadlocks. The victim is chosen deterministically by the execution's deadlock policy. | R23 (1:M, optional) + Constraint |
| BR-53 | All runs of one deadlock, and all runs of one anomaly, belong to the same execution. | Constraint (shared execution_id) |
| BR-54 | An anomaly involves one or more transaction runs, each with a role (for example reader or writer); a run may take part in many anomalies. | R24, R25 (M:N resolved by ANOMALY_MEMBER) |
| BR-55 | The phenomenon of an anomaly is one of G0, G1a, G1b, G1c, G-single, G2-item or G2 (Adya's classification of isolation anomalies). | ANOMALY.phenomenon |
| BR-56 | is_serializable is empty while an execution runs. When it completes, it is true exactly when the conflict graph of its committed runs has no cycle. | EXECUTION.is_serializable |
| BR-57 | The numbers of commits, aborts and waits of an execution are derived from its runs and events; they are calculated, not stored. | UML derived attributes /commitCount, /abortCount |

### Database audit

| ID | Rule | Shown in the design as |
|---|---|---|
| BR-58 | An audit includes one or more uploaded files. Each uploaded file belongs to exactly one audit. | R28 (1:M, mandatory) |
| BR-59 | The input level of an audit decides which files it needs: level 1 needs a schema dump; level 2 also needs a data dump or a statistics export; level 3 also needs a workload file. | AUDIT.input_level + Constraint |
| BR-60 | Every uploaded file is validated before analysis: only allowed statement types may appear. If any file is rejected, the audit ends with status FAILED. Uploaded SQL is never executed against the application database, only inside an isolated, temporary sandbox. | UPLOADED_FILE.validation_status + Constraint |
| BR-61 | Uploaded files and the sandbox are deleted at purge_after (by default 24 hours after the audit is created); findings are kept. | AUDIT.purge_after |
| BR-62 | The status of an audit follows QUEUED → RESTORING → ANALYZING → DONE, or FAILED from any step. health_score (0–100) has a value only when the audit is DONE. | AUDIT.status, AUDIT.health_score |
| BR-63 | An audit produces zero or more findings. Each finding belongs to exactly one audit. | R29 (1:M) |
| BR-64 | Each finding is reported by exactly one audit rule; a rule may be violated in many audits, or never. | R30 (1:M) |
| BR-65 | A rule runs in an audit only if it is enabled and the audit's input level is at least the rule's required input level. | AUDIT_RULE.required_input_level + Constraint |
| BR-66 | Rule codes are unique and start with the letter of their category: S schema, N normalization, D data integrity, P performance, C concurrency. | AUDIT_RULE: PK rule_code |
| BR-67 | A rule reports the same database object at most once per audit. | FINDING: U1 (audit_id, rule_code, object_ref) |
| BR-68 | A finding's severity starts from the rule's default severity. Its confidence is between 0 and 1; findings inferred from data (for example a candidate functional dependency) have confidence below 1 and need the user's confirmation. | FINDING.severity, FINDING.confidence |
| BR-69 | A concurrency finding may be reproduced by at most one simulation, and a simulation reproduces at most one finding. confirmed_on_pg is empty until the finding is replayed on a real PostgreSQL sandbox. | R31 (1:1, optional) + FINDING: U2 |
| BR-70 | An audit may be a re-audit of one earlier audit of the same user; an audit may have many re-audits. This is used to show which findings were fixed and which are new. | R27 (unary 1:M) + Constraint |
| BR-71 | The status of a finding is OPEN, ACKNOWLEDGED, FIXED or FALSE_POSITIVE, and only the audit's owner may change it. | FINDING.status |

## 2. Relationships

Cardinality (min,max): *A side* = how many A relate to one B; *B side* = how many B relate to one A.

| ID | Entity A | Relationship | Entity B | A side | B side | Connectivity | Type |
|---|---|---|---|---|---|---|---|
| R01 | USER | creates | SIMULATION | (1,1) | (0,N) | 1:M | Non-identifying |
| R02 | SIMULATION | is derived from | SIMULATION | (0,1) | (0,N) | Unary 1:M | Non-identifying |
| R03 | SIMULATION | defines | DATA_ITEM | (1,1) | (1,N) | 1:M | Non-identifying |
| R04 | SIMULATION | contains | SIM_TRANSACTION | (1,1) | (1,N) | 1:M | Non-identifying |
| R05 | SIM_TRANSACTION | consists of | OPERATION | (1,1) | (1,N) | 1:M | Non-identifying |
| R06 | DATA_ITEM | is accessed by | OPERATION | (0,1) | (0,N) | 1:M | Non-identifying |
| R07 | SIMULATION | is run as | EXECUTION | (1,1) | (0,N) | 1:M | Non-identifying |
| R08 | USER | starts | EXECUTION | (1,1) | (0,N) | 1:M | Non-identifying |
| R09 | EXECUTION | runs | TRANSACTION_RUN | (1,1) | (1,N) | 1:M | Identifying |
| R10 | SIM_TRANSACTION | is instantiated as | TRANSACTION_RUN | (1,1) | (0,N) | 1:M | Identifying |
| R11 | EXECUTION | records | EXECUTION_EVENT | (1,1) | (0,N) | 1:M | Identifying |
| R12 | TRANSACTION_RUN | is subject of | EXECUTION_EVENT | (0,1) | (0,N) | 1:M | Non-identifying |
| R13 | OPERATION | is attempted in | OPERATION_EVENT | (1,1) | (0,N) | 1:M | Non-identifying |
| R14 | DATA_VERSION | is read by | OPERATION_EVENT | (0,1) | (0,N) | 1:M | Non-identifying |
| R15 | DATA_ITEM | is locked in | LOCK_EVENT | (1,1) | (0,N) | 1:M | Non-identifying |
| R16 | DATA_ITEM | has | DATA_VERSION | (1,1) | (0,N) | 1:M | Non-identifying |
| R17 | TRANSACTION_RUN | creates | DATA_VERSION | (1,1) | (0,N) | 1:M | Non-identifying |
| R18 | TRANSACTION_RUN | is source of | DEPENDENCY_EDGE | (1,1) | (0,N) | 1:M | Non-identifying |
| R19 | TRANSACTION_RUN | is target of | DEPENDENCY_EDGE | (1,1) | (0,N) | 1:M | Non-identifying |
| R20 | DATA_ITEM | causes | DEPENDENCY_EDGE | (0,1) | (0,N) | 1:M | Non-identifying |
| R21 | TRANSACTION_RUN | takes part in | DEADLOCK_MEMBER | (1,1) | (0,N) | 1:M | Identifying |
| R22 | DEADLOCK | is formed by | DEADLOCK_MEMBER | (1,1) | (2,N) | 1:M | Identifying |
| R23 | TRANSACTION_RUN | is victim of | DEADLOCK | (0,1) | (0,N) | 1:M | Non-identifying |
| R24 | TRANSACTION_RUN | takes part in | ANOMALY_MEMBER | (1,1) | (0,N) | 1:M | Identifying |
| R25 | ANOMALY | involves | ANOMALY_MEMBER | (1,1) | (1,N) | 1:M | Identifying |
| R26 | USER | requests | AUDIT | (1,1) | (0,N) | 1:M | Non-identifying |
| R27 | AUDIT | is re-audit of | AUDIT | (0,1) | (0,N) | Unary 1:M | Non-identifying |
| R28 | AUDIT | includes | UPLOADED_FILE | (1,1) | (1,N) | 1:M | Non-identifying |
| R29 | AUDIT | produces | FINDING | (1,1) | (0,N) | 1:M | Non-identifying |
| R30 | AUDIT_RULE | is violated in | FINDING | (1,1) | (0,N) | 1:M | Non-identifying |
| R31 | FINDING | is reproduced by | SIMULATION | (0,1) | (0,1) | 1:1 | Non-identifying |

## 3. Entities and attributes (conceptual data dictionary)

### USER — Accounts

A registered person who designs simulations, runs them and uploads databases for auditing.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| user_id | PK | Integer | Yes |  |
| full_name |  | String | Yes |  |
| email | U1 | String | Yes |  |
| password_hash |  | String | Yes |  |
| role |  | UserRole | Yes | Domain: STUDENT, INSTRUCTOR, ADMIN |
| created_at |  | DateTime | Yes |  |

### SIMULATION — Simulation design

A saved concurrency scenario: a set of data items, transactions and one global schedule.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| simulation_id | PK | Integer | Yes |  |
| owner_id | FK1 | Integer | Yes | References USER |
| parent_simulation_id | FK2 | Integer | No | References SIMULATION; Set when created through what-if analysis |
| name |  | String | Yes |  |
| description |  | String | No |  |
| is_public |  | Boolean | Yes | Public simulations can be run by other users |
| created_at |  | DateTime | Yes |  |
| updated_at |  | DateTime | Yes |  |

### DATA_ITEM — Simulation design

A logical database object (A, B, a row such as D1) that transactions read and write, with its initial value.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| item_id | PK | Integer | Yes |  |
| simulation_id | FK1,U1 | Integer | Yes | References SIMULATION |
| item_key | U1 | String | Yes |  |
| initial_value |  | JSON | Yes | Scalar or row, e.g. {"on_call": true} |

### SIM_TRANSACTION — Simulation design

A transaction definition (T1, T2 ...) inside a simulation. It has no runtime status of its own.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| transaction_id | PK | Integer | Yes |  |
| simulation_id | FK1,U1 | Integer | Yes | References SIMULATION |
| label | U1 | String | Yes |  |
| description |  | String | No |  |

### OPERATION — Simulation design

One step of a transaction (READ, WRITE, SCAN, COMMIT ...) with its order inside the transaction and its position in the global schedule.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| operation_id | PK | Integer | Yes |  |
| transaction_id | FK1,U1 | Integer | Yes | References SIM_TRANSACTION |
| item_id | FK2 | Integer | No | References DATA_ITEM; Empty for COMMIT, ABORT and SCAN |
| seq_in_txn | U1 | Integer | Yes |  |
| schedule_position |  | Integer | Yes | Global interleaving order |
| op_type |  | OpType | Yes | Domain: READ, WRITE, SCAN, INSERT, DELETE, COMMIT, ABORT, LOCK_S, LOCK_X, UNLOCK |
| write_value |  | JSON | No | Only for WRITE / INSERT |
| predicate |  | JSON | No | Only for SCAN |

### EXECUTION — Execution engine

One run of a simulation under one configuration (mechanism, isolation level, deadlock policy).

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| execution_id | PK | Integer | Yes |  |
| simulation_id | FK1 | Integer | Yes | References SIMULATION |
| started_by | FK2 | Integer | Yes | References USER |
| concurrency_mode |  | ConcurrencyMode | Yes | Domain: BASIC_2PL, STRICT_2PL, MVCC_SI, MVCC_SSI |
| isolation_level |  | IsolationLevel | Yes | Domain: READ_UNCOMMITTED, READ_COMMITTED, REPEATABLE_READ, SNAPSHOT, SERIALIZABLE |
| deadlock_policy |  | DeadlockPolicy | Yes | Domain: DETECT_YOUNGEST, DETECT_FEWEST_LOCKS, WAIT_DIE, WOUND_WAIT, TIMEOUT |
| restart_aborted |  | Boolean | Yes | Restart victims after abort |
| engine_version |  | String | Yes | For reproducibility |
| status |  | ExecutionStatus | Yes | Domain: CREATED, RUNNING, PAUSED, BLOCKED, DEADLOCKED, COMPLETED, FAILED |
| current_step |  | Integer | Yes |  |
| started_at |  | DateTime | No |  |
| finished_at |  | DateTime | No |  |
| is_serializable |  | Boolean | No | Empty until completed |

### TRANSACTION_RUN — Execution engine

The runtime state of one transaction inside one execution (associative entity between EXECUTION and SIM_TRANSACTION).

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| execution_id | PK,FK1 | Integer | Yes | References EXECUTION |
| transaction_id | PK,FK2 | Integer | Yes | References SIM_TRANSACTION |
| status |  | TxnStatus | Yes | Domain: ACTIVE, BLOCKED, COMMITTED, ABORTED |
| start_ts |  | Integer | Yes | Logical timestamp (step) |
| commit_ts |  | Integer | No |  |
| abort_reason |  | String | No |  |
| restart_count |  | Integer | Yes |  |
| next_op_seq |  | Integer | Yes | Next operation to issue |

### EXECUTION_EVENT — Execution engine

Everything that happens in a step of an execution, in order. Supertype of OPERATION_EVENT and LOCK_EVENT.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| execution_id | PK,FK1,FK2 | Integer | Yes | References EXECUTION; TRANSACTION_RUN |
| step_no | PK | Integer | Yes |  |
| seq_in_step | PK | Integer | Yes |  |
| transaction_id | FK2 | Integer | No | References TRANSACTION_RUN; Empty for system events |
| event_type |  | EventType | Yes | Subtype discriminator; Domain: OPERATION, LOCK, COMMIT, ABORT, DEADLOCK_DETECTED, VICTIM_ABORTED, ANOMALY_DETECTED, STATUS_CHANGE |
| message |  | String | Yes |  |
| details |  | JSON | Yes | Event-specific data |

### OPERATION_EVENT — Execution engine

Subtype: an event that records the attempt to execute one operation and its outcome.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| execution_id | PK,FK1 | Integer | Yes | References EXECUTION_EVENT |
| step_no | PK,FK1 | Integer | Yes | References EXECUTION_EVENT |
| seq_in_step | PK,FK1 | Integer | Yes | References EXECUTION_EVENT |
| operation_id | FK2 | Integer | Yes | References OPERATION |
| version_id | FK3 | Integer | No | References DATA_VERSION; Version read (MVCC reads) |
| outcome |  | OpOutcome | Yes | Domain: EXECUTED, BLOCKED, REJECTED |
| value_read |  | JSON | No |  |

### LOCK_EVENT — Execution engine

Subtype: an event of the lock manager (request, grant, wait, upgrade, release) on one data item.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| execution_id | PK,FK1 | Integer | Yes | References EXECUTION_EVENT |
| step_no | PK,FK1 | Integer | Yes | References EXECUTION_EVENT |
| seq_in_step | PK,FK1 | Integer | Yes | References EXECUTION_EVENT |
| item_id | FK2 | Integer | Yes | References DATA_ITEM |
| lock_mode |  | LockMode | Yes | Domain: S, X |
| lock_action |  | LockAction | Yes | Domain: REQUEST, GRANT, WAIT, UPGRADE, RELEASE |
| queue_position |  | Integer | No | Position in wait queue |

### DATA_VERSION — Execution engine

An MVCC version of a data item, created by a write of a transaction run.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| version_id | PK | Integer | Yes |  |
| item_id | FK1,U1 | Integer | Yes | References DATA_ITEM |
| execution_id | FK2,U1 | Integer | Yes | References TRANSACTION_RUN |
| transaction_id | FK2 | Integer | Yes | References TRANSACTION_RUN |
| version_no | U1 | Integer | Yes |  |
| value |  | JSON | Yes |  |
| created_step |  | Integer | Yes |  |
| commit_ts |  | Integer | No | Empty until creator commits |
| is_deleted |  | Boolean | Yes |  |

### DEPENDENCY_EDGE — Analysis results

A directed edge between two transaction runs of the same execution: wait-for (locking) or conflict (WR, WW, RW).

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| edge_id | PK | Integer | Yes |  |
| execution_id | FK1,FK2 | Integer | Yes | References TRANSACTION_RUN (both) |
| source_txn_id | FK1 | Integer | Yes | References TRANSACTION_RUN |
| target_txn_id | FK2 | Integer | Yes | References TRANSACTION_RUN |
| item_id | FK3 | Integer | No | References DATA_ITEM; Empty for predicate conflicts |
| edge_type |  | EdgeType | Yes | Domain: WAIT_FOR, WR, WW, RW |
| detected_step |  | Integer | Yes |  |
| resolved_step |  | Integer | No | Empty while a wait is active |

### DEADLOCK — Analysis results

A cycle found in the wait-for graph, with the victim chosen to break it.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| deadlock_id | PK | Integer | Yes |  |
| execution_id | FK1 | Integer | Yes | References TRANSACTION_RUN; Required; with victim_txn_id forms FK1 |
| victim_txn_id | FK1 | Integer | No | References TRANSACTION_RUN; Empty until a victim is chosen |
| detected_step |  | Integer | Yes |  |
| resolved_step |  | Integer | No |  |

### DEADLOCK_MEMBER — Analysis results

Bridge entity: which transaction runs form the deadlock cycle, and in which order.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| deadlock_id | PK,FK1 | Integer | Yes | References DEADLOCK |
| transaction_id | PK,FK2 | Integer | Yes | References TRANSACTION_RUN |
| execution_id | FK2 | Integer | Yes | References TRANSACTION_RUN |
| cycle_position |  | Integer | Yes | Order of the run in the cycle |

### ANOMALY — Analysis results

A concurrency anomaly detected in an execution history (Adya phenomena G0, G1a ... G2).

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| anomaly_id | PK | Integer | Yes |  |
| phenomenon |  | Phenomenon | Yes | Domain: G0, G1A, G1B, G1C, G_SINGLE, G2_ITEM, G2 |
| description |  | String | Yes |  |
| detected_step |  | Integer | Yes |  |

### ANOMALY_MEMBER — Analysis results

Bridge entity: which transaction runs take part in an anomaly, and their role.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| anomaly_id | PK,FK1 | Integer | Yes | References ANOMALY |
| transaction_id | PK,FK2 | Integer | Yes | References TRANSACTION_RUN |
| execution_id | FK2 | Integer | Yes | References TRANSACTION_RUN |
| member_role |  | String | Yes | e.g. READER, WRITER |

### AUDIT — Database audit (upload)

One analysis job of a database uploaded by a user.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| audit_id | PK | Integer | Yes |  |
| owner_id | FK1 | Integer | Yes | References USER |
| previous_audit_id | FK2 | Integer | No | References AUDIT; Set for a re-audit |
| input_level |  | Integer {1..3} | Yes |  |
| status |  | AuditStatus | Yes | Domain: QUEUED, RESTORING, ANALYZING, DONE, FAILED |
| schema_fingerprint |  | String | No | Hash of the normalized schema |
| health_score |  | Decimal | No | 0–100, only when DONE |
| created_at |  | DateTime | Yes |  |
| completed_at |  | DateTime | No |  |
| purge_after |  | DateTime | Yes |  |

### UPLOADED_FILE — Database audit (upload)

A file submitted for an audit: schema dump, data dump, statistics export or workload file.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| file_id | PK | Integer | Yes |  |
| audit_id | FK1 | Integer | Yes | References AUDIT |
| file_kind |  | FileKind | Yes | Domain: SCHEMA_DUMP, DATA_DUMP, STATS_EXPORT, WORKLOAD |
| original_name |  | String | Yes |  |
| size_bytes |  | Long | Yes |  |
| sha256 |  | String | Yes | Integrity check of the file |
| storage_path |  | String | Yes |  |
| validation_status |  | ValidationStatus | Yes | Domain: PENDING, ACCEPTED, REJECTED |
| uploaded_at |  | DateTime | Yes |  |

### AUDIT_RULE — Database audit (upload)

The catalog of checks the auditor can run (S003 'FK without index', C001 'lost update' ...).

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| rule_code | PK | String | Yes | e.g. S003, C001 |
| category |  | RuleCategory | Yes | Domain: SCHEMA, NORMALIZATION, INTEGRITY, PERFORMANCE, CONCURRENCY |
| title |  | String | Yes |  |
| description |  | String | Yes |  |
| default_severity |  | Severity | Yes | Domain: INFO, WARNING, ERROR, CRITICAL |
| required_input_level |  | Integer {1..3} | Yes |  |
| is_enabled |  | Boolean | Yes |  |

### FINDING — Database audit (upload)

A problem found in the uploaded database by one rule, with its evidence and suggested fix.

| Attribute | Key | Domain | Required | Notes |
|---|---|---|---|---|
| finding_id | PK | Integer | Yes |  |
| audit_id | FK1,U1 | Integer | Yes | References AUDIT |
| rule_code | FK2,U1 | String | Yes | References AUDIT_RULE |
| simulation_id | FK3,U2 | Integer | No | References SIMULATION; Simulation that reproduces it |
| object_ref | U1 | String | Yes | e.g. orders.customer_id |
| severity |  | Severity | Yes | Domain: INFO, WARNING, ERROR, CRITICAL |
| explanation |  | String | Yes |  |
| evidence |  | JSON | Yes |  |
| fix_sql |  | String | No | Suggested migration |
| confidence |  | Decimal {0..1} | Yes |  |
| confirmed_on_pg |  | Boolean | No |  |
| status |  | FindingStatus | Yes | Domain: OPEN, ACKNOWLEDGED, FIXED, FALSE_POSITIVE |


# 01 — Product Specification (Java desktop application)

## 1. Vision

Concurrency control is one of the hardest database topics: students read about locks, Two-Phase
Locking, MVCC, isolation levels, deadlocks and serializability, but rarely *see* them execute. At the
same time, people build databases whose schemas and transactions hide real bugs (missing keys,
unnormalized tables, lost updates, write skew) that nobody explains to them.

**DBSim** is a desktop application that makes both visible:
- **Learn:** build a schedule of transactions and watch a concurrency mechanism execute it step by step.
- **Audit:** load your own database dump and get a report of its problems, where every concurrency bug
  comes with a replayable simulation.

## 2. Users and roles

The application has a login screen; accounts are rows of `app_user` (BCrypt password hashes).

| Role | Can do |
|---|---|
| STUDENT (default on registration) | Create / edit / run own simulations; run and derive public simulations; audit own databases; view own results and reports |
| INSTRUCTOR | Everything a student can + mark own simulations public (templates for the class) |
| ADMIN | Manage users and roles; enable / disable audit rules; see all data |

Demo accounts from the sample data (password `Dbsim2026!` for all): `admin@dbsim.ps`,
`rana.haddad@dbsim.ps` (instructor), `omar.saleh@stu.dbsim.ps`, `lina.odeh@stu.dbsim.ps`,
`yousef.nasser@stu.dbsim.ps`, `huda.khalil@stu.dbsim.ps` (students).

## 3. Scope

In scope: login/registration, simulation editor, template library, execution engine and step player,
execution comparison, analysis (conflict graph, serializability, anomalies, deadlocks), database
audit (file picker, sandbox, rules, findings, replay), PDF reports, admin screens, a "Database" screen
that shows views / runs course queries.

Out of scope: website, REST API, mobile app, multi-user networking (each student runs the app against
their own local PostgreSQL), auditing non-PostgreSQL databases, parsing application source code.

## 4. User stories (backlog)

**M** = must (graded MVP), **S** = should, **C** = could. IDs are used in tests and commit messages.

### A — Accounts
| ID | Story | Acceptance criteria | P |
|---|---|---|---|
| US-A1 | As a new user I want to register so that my work is saved. | Name, email, password (≥ 8 chars, a letter and a digit); email unique case-insensitively; stored as BCrypt; role STUDENT; logged in afterwards. | M |
| US-A2 | As a user I want to log in so that I see my own data. | Wrong email or password → one generic message; the session holds the current user until logout. | M |
| US-A3 | As an admin I want to change a user's role. | ADMIN only; the last ADMIN cannot be demoted. | S |

### B — Simulation design
| ID | Story | Acceptance criteria | P |
|---|---|---|---|
| US-B1 | As a student I want to create a simulation with data items, transactions and a schedule. | Editor: items (key + initial value), transactions (T1, T2 …), operations per transaction, global schedule order; saved in one DB transaction. | M |
| US-B2 | As a student I want the editor to validate my schedule. | Errors shown next to the offending element (business rules BR-09…BR-24): broken transaction order, missing COMMIT/ABORT, WRITE without value, unknown item, duplicate labels/keys, explicit locks (warning: only lock-based modes), < 2 transactions (warning). Save disabled while errors exist. | M |
| US-B3 | As a student I want to start from a template. | Template library = public simulations; "Use template" creates a private copy with `parent_simulation_id` set. | M |
| US-B4 | As a student I want to duplicate a simulation and change it ("what-if"). | "Duplicate" derives a copy; a simulation that already has executions is read-only (button "Duplicate to edit"). | M |
| US-B5 | As an instructor I want to publish a simulation. | Only INSTRUCTOR/ADMIN can tick "public"; others can view, run and derive it but not edit it. | S |
| US-B6 | As a student I want to see whether my schedule is conflict-serializable before running it. | Precedence graph of the schedule as written; cycle highlighted; serial order if acyclic. | S |

### C — Execution
| ID | Story | Acceptance criteria | P |
|---|---|---|---|
| US-C1 | As a student I want to run a simulation under a mechanism and isolation level. | Dialog offers only valid combinations (same rule as `ck_execution_mode_isolation`), deadlock policy, restart-aborted flag. | M |
| US-C2 | As a student I want Next / Previous / Play / Run-to-end. | Next executes one step and shows its events; Previous shows an earlier step's state (replay, no DB change); Play steps automatically at a chosen speed; Run-to-end finishes. | M |
| US-C3 | As a student I want the lock table, wait queues and wait-for graph at every step. | Holders + modes + FIFO queue per item; WFG with the deadlock cycle in red and the victim marked. | M |
| US-C4 | As a student I want MVCC version chains and snapshots. | Per item: versions (value, creator, commit ts); per transaction: snapshot ts. | M |
| US-C5 | As a student I want the issued and executed schedules side by side. | Two aligned timelines; blocked operations visible where issued and where they finally ran. | M |
| US-C6 | As a student I want the final analysis. | Conflict graph, serializable verdict + serial order, anomalies (Adya code + classic name + transactions), deadlocks, recoverability class, metrics, final values. | M |
| US-C7 | As a student I want to compare executions of one simulation. | 2–4 executions side by side (from view `v_execution_summary`). | S |
| US-C8 | As a student I want a PDF report of an execution. | JasperReports PDF opened in the default viewer. | M |

### D — Database audit
| ID | Story | Acceptance criteria | P |
|---|---|---|---|
| US-D1 | As a student I want to audit my schema file. | File chooser for `.sql` (≤ 5 MB); validated; restored into a sandbox DB; schema rules run; findings listed by severity with explanation and fix SQL. | M |
| US-D2 | As a student I want to add a workload file to find concurrency bugs. | `workload.yaml` (see `05-auditor.md §6`); concurrency rules run. | S |
| US-D3 | As a student I want to replay a concurrency finding in the simulator. | "Replay" creates (once) a simulation linked to the finding and opens the run dialog with a suggested configuration. | S |
| US-D4 | As a student I want to add a data dump to find normalization and integrity problems. | Level-2 input; data rules run; inferred findings have confidence < 1. | S |
| US-D5 | As a student I want to mark findings acknowledged / fixed / false positive. | Owner only; health score updates (DB trigger). | M |
| US-D6 | As a student I want to re-audit and see the difference. | New audit references the previous one; diff: resolved / still open / new. | C |
| US-D7 | As a student I want an audit PDF report. | JasperReports PDF. | M |
| US-D8 | As an admin I want to enable/disable audit rules. | Toggle in the rule catalog screen. | S |

### E — Platform
| ID | Story | Acceptance criteria | P |
|---|---|---|---|
| US-E1 | As a user I want a dashboard of my recent work. | Last 5 simulations, executions and audits with status. | M |
| US-E2 | As a user I want my uploaded files deleted automatically. | Copies and sandbox DBs removed after `purge_after` (checked at start-up and every 15 min while running). | S |
| US-E3 | As a student/instructor I want a "Database" screen that shows the course SQL objects working. | Tabs: views (`v_execution_summary`, `v_audit_report`, `v_finding_detail`) in tables; functions (`fn_audit_health_score`, `fn_execution_throughput`) callable with a parameter; a log of trigger rejections caught by the app. | M |

## 5. Functional requirements

| ID | Requirement | Stories |
|---|---|---|
| FR-01 | Register, authenticate and authorise users with roles STUDENT, INSTRUCTOR, ADMIN. | A1–A3 |
| FR-02 | Store simulations (items, transactions, operations, schedule) enforcing BR-09…BR-24. | B1, B2 |
| FR-03 | Validate a simulation and report all issues with their location. | B2 |
| FR-04 | Provide public templates and derive private copies. | B3–B5 |
| FR-05 | Compute static conflict-serializability of a schedule. | B6 |
| FR-06 | Execute a simulation deterministically, one step at a time, under the mechanisms, isolation levels and deadlock policies of `04-engine.md`. | C1, C2 |
| FR-07 | Persist every execution event (append-only) and reconstruct the state at any earlier step. | C2–C5 |
| FR-08 | Detect deadlocks, choose victims per policy, record them. | C3 |
| FR-09 | Compute conflict graph, verdict, serial order, anomalies, recoverability of a finished execution. | C6 |
| FR-10 | Compare executions of one simulation. | C7 |
| FR-11 | Generate PDF reports with JasperReports. | C8, D7 |
| FR-12 | Accept audit files at input levels 1–3, validate, restore in a sandbox and run enabled rules. | D1, D2, D4 |
| FR-13 | Turn concurrency findings into replayable simulations. | D3 |
| FR-14 | Maintain finding status and the audit health score. | D5 |
| FR-15 | Purge uploaded copies and sandbox databases after `purge_after`. | E2 |
| FR-16 | Show the database views and functions working from the UI. | E3 |

## 6. Non-functional requirements

| ID | Category | Requirement |
|---|---|---|
| NFR-01 | Performance | One step (engine + DB write) completes in < 200 ms for simulations ≤ 10 transactions / 50 operations. |
| NFR-02 | Performance | "Previous step" (replay) shows in < 300 ms for executions ≤ 500 steps. |
| NFR-03 | Responsiveness | The UI never freezes: all DB, engine, audit and report work runs off the JavaFX thread with a progress indicator. |
| NFR-04 | Reliability | Engine determinism: same simulation + configuration + engine version ⇒ identical events (tested). |
| NFR-05 | Data integrity | Every business rule enforced by the schema (constraints + triggers) is also checked by the app before saving, and a DB rejection is shown to the user as a clear message. |
| NFR-06 | Security | Passwords hashed with BCrypt; uploaded SQL runs only in a sandbox DB as a restricted role with `statement_timeout = 5s`; files ≤ 5 MB. |
| NFR-07 | Usability | A new user can open the "Lost update" template and run it to the end in < 2 minutes. Colour is never the only signal. |
| NFR-08 | Portability | Runs on Windows, macOS and Linux with Java 21 and PostgreSQL 16+. |
| NFR-09 | Maintainability | A new concurrency mechanism or audit rule is added by implementing one interface (Strategy). |

## 7. Database-course requirements (from the course slides) — all must be demonstrable

| Requirement | Where |
|---|---|
| Application with a good interactive GUI in Java | the whole JavaFX app |
| Conceptual design (Crow's Foot + UML, draw.io), business rules (Word) | `docs/reference/` (submitted) |
| ER-to-relational mapping, referential integrity schema (draw.io) | `docs/reference/Referential_Integrity_Schema.drawio` (submitted) |
| DDL with CREATE + ALTER and all constraints; ≥ 5 rows per table | `docs/database/01_*.sql`, `02_*.sql` (submitted) |
| pgAdmin 4 ERD screenshots | taken by the student from pgAdmin (submitted) |
| Dedicated database user and schema | `scripts/create-database.sql` |
| Views | `v_execution_summary`, `v_audit_report`, `v_finding_detail` used by screens and reports |
| JDBC (statements, prepared statements, result sets, transactions) | sandbox + catalog code, `docs/03-database.md §8` |
| JPA (entities, `EntityManager`, repositories) | `docs/03-database.md §8` |
| JasperReports | execution and audit PDF reports |
| Normalization (FDs, 3NF/BCNF) | design notes in `docs/03-database.md`; auditor rules N001/N003 |
| PL/pgSQL functions and triggers | `03_functions_triggers_views.sql`, used and shown in the app (US-E3) |

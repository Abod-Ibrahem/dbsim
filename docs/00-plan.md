# 00 — Project plan (agreed 2026-12-10)

This is the current plan. Where another doc disagrees with it, this one wins.

## 1. What we are building

A Java desktop app, as simple as possible, that connects to the PostgreSQL database we already have.
The database and the submitted ERD do not change.

1. Log in or register.
2. Create a simulation: items, transactions and a schedule.
3. Run it step by step and watch locks, waiting, deadlocks and versions.
4. Look at saved runs, compare two of them, and view the sample audits.
5. Use the database's views, functions and triggers from the app.
6. Print two PDF reports: a simulation run and an audit.

## 2. Tools

| Part | Choice |
|---|---|
| Language | Java 21, one Maven project |
| Screens | JavaFX with FXML |
| Database | PostgreSQL, the database built in pgAdmin from `docs/database/` |
| JPA | Hibernate, used directly through `EntityManager` |
| JDBC | `Connection`, `PreparedStatement`, `ResultSet`, commit and rollback |
| Reports | JasperReports |
| Passwords | A small BCrypt library that accepts `$2b$` hashes (the sample accounts use them) |

Not used: Spring Boot, Spring Data, `JdbcTemplate`, Flyway, Docker, multiple modules.

The app connects as its own user, `dbsim_app`, not `postgres`. Connection settings live in a local
file that is never committed.

## 3. What the simulator supports

**Operations:** READ, WRITE, COMMIT, ABORT.

| Feature | How it works |
|---|---|
| Strict 2PL | `04-engine.md` §2 and §3 (automatic locks only) |
| MVCC | Snapshots and versions, `04-engine.md` §4.1 and §4.2 |
| **Isolation levels** | 2PL: READ UNCOMMITTED, READ COMMITTED, SERIALIZABLE. MVCC: READ COMMITTED, SNAPSHOT |
| **Compare two runs** | Two saved runs of the same simulation, side by side |
| Deadlock detection | Find the cycle, abort the youngest transaction |
| **Deadlock prevention** | Wait-Die and Wound-Wait, in 2PL only, `04-engine.md` §5 |
| Serializability and anomalies | Conflict graph and detected anomalies, `04-engine.md` §8 |
| **Recoverability** | Strict, cascadeless, recoverable or non-recoverable, `04-engine.md` §6.4. Calculated when shown; there is no column for it |

An aborted transaction stays aborted; it does not restart.

2PL offers no REPEATABLE READ because, without SCAN, it behaves exactly like SERIALIZABLE.

## 4. Steps and who does what

| Step | Abdalkareem | Qusay | Done when |
|---|---|---|---|
| **1. Start** | Java project, login and register, JPA classes for users and simulations | Database connection and user, JPA classes for runs and audits | A demo account can log in |
| **2. Simulations** | Simulation list and editor | Saved runs and audit screens | "Lost update" can be built from scratch and saved, and the sample runs show up |
| **3. Run with Strict 2PL** | Step-by-step screen, deadlock drawing | Engine, saving each step with JDBC | "Classic deadlock" runs, shows the cycle and aborts T2 |
| **4. More concurrency** | Versions list, **compare screen**, serializability and anomalies, **recoverability** | MVCC, **isolation levels**, **Wait-Die and Wound-Wait** | "Lost update" gives the results in `04-engine.md` G-1, and "Classic deadlock" those in G-6, for the modes in §3 |
| **5. Reports and database** | Simulation run PDF | Audit PDF, screen for views, functions and triggers | Both PDFs open and a trigger error shows in the app |
| **6. Finish** | Testing, report, oral practice | Same, together | Each of us can explain all of it |

**Order inside a step**
- Step 1: Abdalkareem pushes the empty project first.
- Step 3: agree on the engine's classes before splitting up; the run screen depends on them.

**Git:** one branch per task, and the other person reviews it before it goes into `main`.

## 5. Left out

- Uploading and checking database dumps (`05-auditor.md`). The app only displays the sample audits.
- Basic 2PL, manual locks, SCAN / INSERT / DELETE, serializable MVCC (SSI), lock timeout, restarts.
- Indexes, until the course covers them.

**What this means for the sample data:** the "Phantom read" and "Write skew: doctors on call" templates
use SCAN, so they can be viewed but not run. Their saved runs can still be viewed and compared. Write
skew can still be shown with a simulation that uses READ and WRITE. The paused run of "Three-way
deadlock" uses a restart, so it can be viewed but not continued.

**To check:** the submitted design shows some of these features. Ask the instructor whether leaving
them out is fine.

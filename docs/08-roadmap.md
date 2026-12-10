# 08 — Roadmap

> **Replaced on 2026-12-10 by [00-plan.md](00-plan.md).** Kept for reference only.

Work top to bottom. A milestone is done when its "done when" holds, `./mvnw verify` is green and you
have summarised the result. **Graded MVP = M0–M6.** M7–M9 only after the MVP works end to end
(the team is short on time — keep the MVP small and solid).

### M0 — Project setup and database
- Parent POM + modules `dbsim-engine`, `dbsim-app`; Maven wrapper; Java 21; JavaFX + Spring Boot (non-web) bootstrap (`02-architecture.md §4`).
- `scripts/create-database.sql`; Flyway V1–V3 built from `docs/database/` (`03-database.md §2`); `SchemaSmokeIT`.
- `application.yml`; start-up error dialog when PostgreSQL is unreachable.
- README: install PostgreSQL 16 + pgAdmin 4, run the setup script, build, run, demo accounts.
- **Done when:** fresh clone → setup script → `./mvnw -pl dbsim-app javafx:run` opens an empty login
  window and the `dbsim` database contains all 20 tables with the sample data.

### M1 — Login, main window, read-only browsing
- Entities + repositories for all tables used by the screens below (validate against sample data).
- Login / register (BCrypt), `CurrentUser`, `AccessGuard`, main window with navigation, Dashboard,
  Templates, My simulations, Executions (from `v_execution_summary`), Audits (from `v_audit_report`),
  audit report screen read-only (sample findings), Database screen (views + functions tabs).
- **Done when:** logging in as each demo account shows the right data (students see only their own
  private data; everyone sees the public templates; admin sees all).

### M2 — Simulation editor
- Engine model + `SimulationValidator` in `dbsim-engine` (validation only); `SimulationMapper`;
  editor (items, transactions, schedule drag & drop, validation panel), save, derive/duplicate, publish.
- **Tests:** validator cases for BR-09…BR-24; save/load round trip; read-only rules.
- **Done when:** a student can build the lost-update scenario from scratch and save it; invalid
  schedules cannot be saved.

### M3 — Engine core: Strict 2PL + analysis
- Scheduler (§2), lock manager (S/X, upgrades, FIFO, short S at READ COMMITTED, no S at READ
  UNCOMMITTED), undo log, wait-for graph + DETECT_YOUNGEST / DETECT_FEWEST_LOCKS, abort, finish,
  replay, events in the §2.4 order; `Engine.analyze` (DSG, verdict, serial order, Adya anomalies,
  recoverability); static precedence-graph analysis for the editor.
- **Tests:** golden STRICT_2PL rows of G-1, G-2, G-3, G-6 (detect policies); sample executions 1, 4, 6;
  determinism; replay property.

### M4 — Step player and persistence
- `ExecutionService` (start, step with `SELECT … FOR UPDATE`, run to end, state at step k),
  `ExecutionWriter` (JdbcTemplate batch), cache; run dialog; step player with all panels; analysis
  panel; compare screen.
- **Tests:** IT — stepping persists events, runs, edges, deadlocks + members, anomalies; state at step
  k equals live state; stale `expectedStep` rejected.
- **Done when:** the "Classic deadlock" template runs step by step with the cycle drawn and the victim
  chosen, and the stored rows look like sample execution 6.

### M5 — MVCC and more 2PL behaviour
- MVCC_SI (versions, visibility per isolation level, first-updater-wins) + version-chain panel;
  BASIC_2PL (lock point, early release, cascading aborts); explicit locking mode with violation flags;
  predicate locks + SCAN / INSERT / DELETE; WAIT_DIE, WOUND_WAIT, TIMEOUT; restart of aborted transactions.
- **Tests:** all remaining golden rows except MVCC_SSI; sample executions 2, 3, 5, 7, 8, 9, 10, 11.

### M6 — Reports and database showcase
- JasperReports execution and audit reports (from the views) with PDF export; Database screen
  "Triggers" tab (caught rejections) and "SQL objects" tab; admin screens (users, rule toggle);
  polish error messages for constraint/trigger violations.
- **Done when:** both PDFs open from the app, and every row of `01-product-spec.md §7` can be shown live.

### M7 — Auditor (levels 1 and 3)
- `FileStore`, `SqlScriptSplitter`, `DumpValidator`, sandbox create/restore/drop (classic JDBC),
  `CatalogIntrospector`, `RuleRunner`, S-rules, workload parser, C001 + C003–C006, P002, P004,
  counterexample → simulation, purge; upload wizard; live audit report.
- **Tests:** splitter/validator (malicious input), each rule on small models, `BadShopAuditIT` run 1
  (10 findings) and run 2 without level-2 rules.

### M8 — Level-2 audit rules and demo
- Data restore order (FKs last; failures → D002), D002–D005, N001, N003 (FD check + closure), P001,
  re-audit diff; demo checklist; final README.
- **Tests:** `BadShopAuditIT` run 2 = exactly 22 findings.

### M9 — Stretch (only if time remains)
MVCC_SSI; C002 write skew; "confirm on PostgreSQL" (replay a counterexample on the sandbox with real
JDBC connections, catch SQLSTATE 40001 / 40P01); view-serializability check; `jpackage` installer.

# 05 — Database Auditor

The auditor analyses a user's PostgreSQL database and reports problems. Its unique feature: every
concurrency finding becomes a **replayable simulation** in the engine.

## 1. Input levels

| Level | Required files (`file_kind`) | How the user produces them | Rules unlocked |
|---|---|---|---|
| 1 | `SCHEMA_DUMP` (.sql) | `pg_dump --schema-only --no-owner --no-privileges -f schema.sql mydb` | S-rules |
| 2 | level 1 + `DATA_DUMP` (.sql with INSERTs) **or** `STATS_EXPORT` (.json, stretch) | `pg_dump --data-only --inserts --no-owner -f data.sql mydb` | + N-rules, D-rules |
| 3 | level 1 (+ optional level-2 files) + `WORKLOAD` (.yaml) | written by the user (§6) | + P-rules, C-rules |

Limits: ≤ 5 MB per file, ≤ 20 MB per audit, ≤ 500 tables, ≤ 100 000 rows restored per table
(INSERTs beyond that are skipped with an INFO note). The upload wizard shows the exact `pg_dump`
commands (copy button) and can save an example `workload.yaml`.

## 2. Pipeline and status lifecycle

```
QUEUED → RESTORING → ANALYZING → DONE
   └──────────┴───────────┴─────→ FAILED (reason stored in audit evidence / logged)
```

1. **Store** copies (`FileStore`): `{dbsim.data-dir}/uploads/audit-{auditId}/file-{fileId}.bin` — never the
   original name; `storage_path` holds the relative path.
   Compute SHA-256 and size; insert `uploaded_file` rows (`PENDING`).
2. **Validate** each SQL file with `DumpValidator` (§3.2) → `ACCEPTED` / `REJECTED`. Any rejection ⇒ FAILED.
   Workload YAML is parsed and schema-validated (§6) → ACCEPTED/REJECTED.
3. **Restore** into a fresh sandbox database (§3.3), order: schema statements except FOREIGN KEY
   constraints → data INSERTs → FOREIGN KEY constraints one by one (each failure ⇒ D002 finding,
   restore continues) → `ANALYZE`.
4. **Introspect** the sandbox with `CatalogIntrospector` (plain JDBC) → `SchemaModel` (§4).
5. **Run rules** (`RuleRunner`): every enabled `audit_rule` whose `required_input_level ≤ audit.input_level`
   and whose Java `RuleCheck` exists. Collect findings, de-duplicate on `(rule_code, object_ref)`.
6. **Persist** findings, set status DONE (trigger computes `health_score`). For concurrency findings,
   build the counterexample (§8) lazily when the user clicks Replay.
7. **Purge** (scheduled): after `purge_after`, delete stored files and `DROP DATABASE … WITH (FORCE)`.

## 3. Security (non-negotiable)

### 3.1 Threat model
Uploaded SQL is hostile input. Risks: reading/writing server files (`COPY … PROGRAM`, `COPY … TO`),
executing code (`DO`, untrusted languages, extensions), privilege changes (`ALTER ROLE`, `GRANT`),
resource exhaustion, SQL injection through identifiers in our own analysis queries.

### 3.2 `DumpValidator` (allow-list)
- Split the script with our own `SqlScriptSplitter` (handles `'…'` strings, `"…"` identifiers,
  `$tag$…$tag$` dollar quotes, `--` and `/* */` comments). psql meta-commands (`\connect`, `\.`, …) ⇒ REJECT.
- Classify each statement by its leading keywords:

| Class | Statements |
|---|---|
| **EXECUTE** | `CREATE SCHEMA`, `CREATE TABLE`, `CREATE [UNIQUE] INDEX`, `CREATE SEQUENCE`, `CREATE TYPE`, `CREATE DOMAIN`, `CREATE VIEW`, `ALTER TABLE … ADD/ALTER/DROP DEFAULT/SET NOT NULL/ADD CONSTRAINT/ALTER COLUMN`, `ALTER SEQUENCE … OWNED BY`, `COMMENT ON`, `INSERT INTO`, `SELECT pg_catalog.setval(…)`, `SET` of a whitelisted parameter (`statement_timeout`, `lock_timeout`, `client_encoding`, `standard_conforming_strings`, `check_function_bodies`, `client_min_messages`, `row_security`, `default_tablespace`, `default_table_access_method`, `xmloption`, `idle_in_transaction_session_timeout`) |
| **SKIP** (not executed, noted as INFO) | `SELECT pg_catalog.set_config(…)`, `GRANT`, `REVOKE`, `ALTER … OWNER TO`, `CREATE FUNCTION`, `CREATE PROCEDURE`, `CREATE TRIGGER`, `CREATE EXTENSION`, `CREATE MATERIALIZED VIEW`, `REFRESH MATERIALIZED VIEW`, `CREATE POLICY`, `ALTER TABLE … ENABLE ROW LEVEL SECURITY`, `CREATE PUBLICATION/SUBSCRIPTION` |
| **REJECT** (whole file rejected) | `COPY` (any; ask for `--inserts`), `DO`, `CALL`, `CREATE/ALTER/DROP ROLE|USER|DATABASE`, `ALTER SYSTEM`, `CREATE LANGUAGE`, `LOAD`, `DROP …` of anything, `TRUNCATE`, `UPDATE`, `DELETE`, `VACUUM`, `LISTEN/NOTIFY`, `PREPARE/EXECUTE`, any unknown statement |

  For `CREATE VIEW` reject if the body calls functions outside `pg_catalog` (keep simple: reject when
  it contains `(` immediately after an identifier that is not a known built-in — or simply SKIP views).

### 3.3 Sandbox
- A **separate, temporary database on the same local PostgreSQL server** (the student has one server).
  The `dbsim` database is never touched by uploaded SQL.
- `SandboxManager` connects to `postgres` as `dbsim_sandbox_admin` (`CREATEDB`, member of
  `dbsim_sandbox`, **not** superuser — created by `scripts/create-database.sql`):
  `CREATE DATABASE dbsim_sbx_<audit_id> OWNER dbsim_sandbox`, then `REVOKE ALL ON DATABASE … FROM PUBLIC`.
  The name is generated from the numeric audit id, never from input.
- `SandboxRestorer` connects to that database as `dbsim_sandbox_admin` and immediately runs
  `SET ROLE dbsim_sandbox` (`NOSUPERUSER NOCREATEDB NOCREATEROLE`), with `statement_timeout = 5s`,
  `lock_timeout = 2s`, `idle_in_transaction_session_timeout = 30s`;
  executes EXECUTE-class statements one by one with **classic JDBC** (`Statement.execute`, manual
  commit per batch of 500 INSERTs, rollback on error). Per-statement errors are collected; > 20 errors ⇒ FAILED.
- One audit restoring/analysing at a time (single-thread audit executor).
- Every analysis query that needs identifiers uses `quoteIdentifier()` (double quotes, doubled inner
  quotes) or reads names only from `pg_catalog` and passes values as `PreparedStatement` parameters.
  Never concatenate raw user text into SQL.

## 4. Internal representation (`SchemaModel`)

Built from the sandbox catalog (`pg_catalog` / `information_schema`), not by parsing DDL ourselves:

```java
record SchemaModel(Map<String, TableInfo> tables) {}          // key = "schema.table"
record TableInfo(String schema, String name, List<ColumnInfo> columns, List<String> primaryKey,
                 List<List<String>> uniques, List<ForeignKeyInfo> foreignKeys, List<IndexInfo> indexes,
                 List<String> checks, long estimatedRows) {}
record ColumnInfo(String name, String type, boolean nullable, String defaultExpr, boolean isEnum) {}
record ForeignKeyInfo(String name, List<String> columns, String refTable, List<String> refColumns,
                      String onDelete, boolean deferrable) {}
record IndexInfo(String name, List<String> columns, boolean unique, boolean partial,
                 boolean expression, String method) {}
record RuleContext(SchemaModel schema, Optional<DataAccess> data, Optional<Workload> workload,
                   SandboxConnectionProvider sandbox, int inputLevel) {}
```

`DataAccess` offers safe helpers for level-2 rules (`countDistinct`, `sample(table, n)` using
`TABLESAMPLE SYSTEM` for big tables, `fdHolds(table, lhs, rhs)` — see §5.2).

## 5. Rule engine

```java
public interface RuleCheck {                 // Strategy pattern
    String code();                            // "S003" — must exist in audit_rule
    List<FindingDraft> check(RuleContext ctx);
}
record FindingDraft(String objectRef, Severity severity, String explanation, JsonNode evidence,
                    String fixSql, BigDecimal confidence) {}
```
Each rule is a Spring `@Component`; `RuleRunner` gets `List<RuleCheck>` injected, filters by the
catalog (`is_enabled`, input level), runs each in a try/catch (a failing rule produces a log entry, not a
failed audit). Explanations reference course theory (e.g. "violates 3NF because zip → city and zip is not a key").

### 5.1 Rule catalog and detection logic

MVP = rules with `is_enabled = true` in the `audit_rule` rows of `02_insert_data.sql` (Flyway V3). Stretch rules are seeded disabled; enable them when implemented.

| Code | Detection | Fix suggestion |
|---|---|---|
| S001 | table has no PK | `ALTER TABLE t ADD PRIMARY KEY (…)` or add identity column |
| S002 | FK column type ≠ referenced column type (`format_type`) | `ALTER TABLE … ALTER COLUMN … TYPE …` |
| S003 | FK columns are not the leading columns (any order) of a non-partial, non-expression index or of the PK | `CREATE INDEX CONCURRENTLY ON t (cols)` |
| S004 | index columns equal to, or a left prefix of, another index of the same method, same partial predicate | `DROP INDEX …` |
| S005 | `real`/`double precision` column whose name matches `price|amount|cost|balance|salary|total|fee|money` | `ALTER COLUMN … TYPE numeric(12,2)` |
| S006 | `timestamp without time zone` | `… TYPE timestamptz` |
| S007 | `text`/`varchar` column named `status|state|type|kind|category|role|level` without CHECK, enum, or FK | add CHECK or enum or lookup table |
| S008 | cycle in the FK graph where every FK is NOT NULL and NOT DEFERRABLE | `DEFERRABLE INITIALLY DEFERRED` on one FK |
| S009 | chain of `ON DELETE CASCADE` of depth ≥ 3 | review cascade |
| S010 | table with ≤ 5 columns containing an id column + an attribute-name column + a value column (names `attr|attribute|key|name` and `value|val`) | model attributes as columns |
| S011 | column pair `x_type` + `x_id` where `x_id` has no FK | separate FKs / supertype table |
| S012 | ≥ 2 columns sharing a prefix and ending in 1..n (`phone1`, `phone2`) | child table |
| N001 | ≥ 30 % of sampled non-null text values contain `,`/`;` separated tokens and the column name suggests a list (`tags`, `*_ids`, plural) | child table (1NF) |
| N002 | FD `X → Y` holds on the data where X is a proper subset of a composite key and Y non-key | decompose (2NF) |
| N003 | FD `X → Y` holds where X is non-key, non-superkey, Y non-key (single-column X for MVP) | decompose (3NF) — generate `CREATE TABLE x_lookup …` + FK migration |
| N004 | stretch: FD whose LHS is not a superkey and RHS is prime (BCNF) | BCNF decomposition |
| D001 | stretch: inclusion dependency `child.col ⊆ parent.key` without FK | add FK |
| D002 | adding a dumped FK failed during restore (orphans) — evidence: count + 5 sample rows | clean orphans, then add FK |
| D003 | duplicates (case-insensitive for emails) in columns named `email|username|national_id|ssn|phone` without UNIQUE | dedupe + `CREATE UNIQUE INDEX` |
| D004 | nullable column with 0 NULLs in a table with ≥ 50 rows | `SET NOT NULL` (INFO) |
| D005 | `end_* < start_*` / `*_to < *_from`; negative values in `quantity|qty|price|amount|stock` | CHECK constraint |
| P001 | `EXPLAIN (GENERIC_PLAN, FORMAT JSON)` (PostgreSQL 16+) of a workload query shows `Seq Scan` on a table with ≥ 10 000 estimated rows | suggested index |
| P002 | WHERE applies a function/cast to a column (`lower(col)`, `col::date`) and no expression index matches | expression index |
| P003 | stretch: composite index suggestion validated with HypoPG | — |
| P004 | `OFFSET` literal ≥ 1000 or `OFFSET :param` | keyset pagination |
| C001–C006 | see §7 | see §7 |

### 5.2 Functional-dependency check (N002/N003)
For candidate `X → Y` (X single column for MVP; skip key columns, skip Y with ~all-distinct values):
```sql
SELECT NOT EXISTS (
  SELECT 1 FROM <t> GROUP BY <X>
  HAVING COUNT(DISTINCT <Y>) > 1
      OR (COUNT(*) FILTER (WHERE <Y> IS NULL) > 0 AND COUNT(DISTINCT <Y>) > 0))
```
(identifiers quoted). An FD that holds on the data is only a **candidate** (confidence 0.6–0.9 based on
row count and distinct ratio); the UI asks the user to confirm. Classify with attribute closure over
the declared keys + discovered FDs (helper `FdAlgebra.closure`, also unit-tested with textbook examples
from DB slides pp.192–202). Stretch: TANE algorithm for multi-column LHS.

## 6. Workload file (`workload.yaml`)

```yaml
database: shop
transactions:
  transfer:
    isolation: READ COMMITTED            # READ UNCOMMITTED | READ COMMITTED | REPEATABLE READ | SERIALIZABLE
    retry_on_serialization_failure: false
    frequency: high                      # optional: low | medium | high (used by P-rules)
    params: [from_id, to_id, amount]
    steps:
      - sql: SELECT balance FROM accounts WHERE id = :from_id
        into: bal                         # the app keeps the result in variable "bal"
      - sql: UPDATE accounts SET balance = :bal - :amount WHERE id = :from_id
      - sql: UPDATE accounts SET balance = balance + :amount WHERE id = :to_id
  register:
    isolation: READ COMMITTED
    params: [email]
    steps:
      - sql: SELECT count(*) FROM users WHERE email = :email
        into: n
        guard: "n == 0"                   # the app continues only if the guard holds
      - sql: INSERT INTO users(email) VALUES (:email)
```
Validation: JSON-Schema-like checks in `WorkloadParser` (unknown keys rejected, ≤ 50 transactions,
≤ 30 steps each). SQL steps must be single SELECT/INSERT/UPDATE/DELETE statements (parsed with JSqlParser;
anything else ⇒ REJECTED). Parameters are `:name`; variables from `into` are `:name` too.

### 6.1 Access extraction (`AccessExtractor`)
Each step → one or more `Access`:
```java
record Access(Kind kind /*READ, WRITE, INSERT, DELETE*/, String table, Set<String> columns,
              KeyPattern key /*e.g. id=:from_id when WHERE is equality on PK/unique, else PREDICATE*/,
              String predicateText, boolean locking /*FOR UPDATE/FOR SHARE or UPDATE/DELETE*/,
              Set<String> defines /*into*/, Set<String> uses /*:vars used in SET/VALUES*/,
              boolean aggregateMax /*SELECT max(col)*/) {}
```

## 7. Concurrency rules

| Code | Applies when | Logic | Severity |
|---|---|---|---|
| **C001 Lost update** | template isolation READ UNCOMMITTED / READ COMMITTED | a non-locking READ of (table, key K) defines variable v; a later WRITE to the same table and key K uses v and writes a column that was read | CRITICAL |
| **C002 Write skew** (stretch) | isolation REPEATABLE READ / SERIALIZABLE-as-SI | static dependency graph over templates (a template may conflict with itself); vulnerable rw edges = rw without a guaranteed ww conflict; finding when two consecutive vulnerable rw edges lie on a cycle (Fekete et al. 2005 dangerous structure) | CRITICAL |
| **C003 Deadlock-prone order** | any | build the lock-order graph: node = (table) for each point-lock (UPDATE/DELETE/SELECT … FOR UPDATE with key K) in template order; edge between consecutive locks; same-table locks with different key params in one template = self-loop (two runs with swapped params deadlock); cycle across templates also reported | ERROR |
| **C004 Check-then-insert** | any | a READ with predicate `col = :p` (guarded) followed by INSERT into the same table setting `col` from `:p`, and no UNIQUE constraint/index covers `col` | ERROR |
| **C005 MAX(id)+1** | any | INSERT uses a variable defined by `SELECT max(col)` (+1) on the same table | ERROR |
| **C006 No retry** | REPEATABLE READ / SERIALIZABLE | `retry_on_serialization_failure` is not true | WARNING |

Fix text for C001 (example): (1) atomic update `UPDATE accounts SET balance = balance - :amount WHERE id = :from_id AND balance >= :amount`;
(2) `SELECT … FOR UPDATE`; (3) REPEATABLE READ + retry on SQLSTATE 40001. For C003: lock rows in a
canonical order, e.g. `SELECT id FROM accounts WHERE id IN (:from_id, :to_id) ORDER BY id FOR UPDATE`.

## 8. Counterexample → simulation (`CounterexampleBuilder`)

`AuditService.replayFinding(findingId)` creates (once) a private simulation owned by the audit owner,
sets `finding.simulation_id`, and opens the run dialog with a **suggested configuration**
(sample data: finding of audit 2 / rule C001 → simulation 8):

| Rule | Simulation built | Suggested config (then compare with) |
|---|---|---|
| C001 | item `A` = `{table}[{key}]`, initial 100; T1 = R(A) W(A,70) C; T2 = R(A) W(A,50) C; schedule R1 R2 W1 W2 C1 C2 (golden G-1) | MVCC_SI / READ_COMMITTED (PostgreSQL default) — compare MVCC_SI / SNAPSHOT |
| C003 | items A, B; T1 = W(A) W(B) C; T2 = W(B) W(A) C; schedule W1(A) W2(B) W1(B) W2(A) C1 C2 (G-6) | STRICT_2PL / READ_COMMITTED — compare WAIT_DIE |
| C004 | rows U1, U2 absent; P = `email = 'x'`; T1 = S(P) I(U1,{email:'x'}) C; T2 = S(P) I(U2,{email:'x'}) C; schedule S1 S2 I1 I2 C1 C2 | MVCC_SI / READ_COMMITTED — result: duplicate rows; compare STRICT_2PL / SERIALIZABLE |
| C005 | like C004 with the max read | same |
| C002 | from the dangerous structure: two SCANs + disjoint writes (G-5) | MVCC_SI / SNAPSHOT — compare MVCC_SSI |

Item keys are sanitized (`^[A-Za-z][A-Za-z0-9_]*$`, ≤ 32 chars); the simulation description explains
the mapping ("A = accounts row with id = :from_id").

## 9. Health score and re-audit diff
- Score = `fn_audit_health_score` (DB function; trigger recomputes on status change of findings).
- Diff (`AuditService.diff(auditId)`): match findings by `(rule_code, object_ref)` between the audit and
  its `previous_audit_id`: **resolved** (only in previous), **persisting**, **new**.

## 10. Test fixtures
`docs/examples/bad_shop/` contains a deliberately flawed schema, data and workload with the list of
findings that must be produced (`expected_findings.md`). Copy them to
`dbsim-app/src/test/resources/audit/bad_shop/` and write `BadShopAuditIT` (Testcontainers PostgreSQL;
create the two sandbox roles in the container first) asserting exactly that set of
`(rule_code, object_ref)`. The sample data already contains the expected result of these audits
(audits 1 and 2), so the screens can be built before the auditor exists.

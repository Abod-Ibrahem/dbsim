# 07 — Testing

Goal: working, demonstrable software for the Database course. Tests protect the engine semantics and
the database integration; no coverage gate is required, but the engine should be thoroughly tested.

| Level | Tools | What |
|---|---|---|
| Engine unit tests | JUnit Jupiter, Hamcrest, `@ParameterizedTest` | every rule in `04-engine.md`; the golden scenarios table (§10) as parameterized tests; `SampleExecutionsTest` (§11); determinism (run twice, equal events); `replay(n) == step^n` |
| Service tests | JUnit + Mockito | validation, authorization (`AccessGuard`), mappers, audit rules on small hand-built `SchemaModel`s, `SqlScriptSplitter`, `DumpValidator` (malicious statements rejected), `WorkloadParser`, `FdAlgebra` |
| Database integration (`*IT`) | Spring Boot test (non-web) + **Testcontainers PostgreSQL 16** | Flyway migrates V1–V3; `SchemaSmokeIT` runs `04_schema_smoke_test.sql`; every repository loads the sample data (enum / jsonb / composite-key mappings); `ExecutionService.step` persists events and deltas in one transaction; a deadlock and its members commit together; a trigger rejection is translated into a readable message; `BadShopAuditIT` (exact expected findings) |
| UI (optional) | TestFX | login → open template → run to end → verdict shown |
| Manual demo checklist | `docs/demo-checklist.md` (write in M8) | the script used for the presentation |

Conventions: test names describe behaviour (`strict2pl_conversionDeadlock_abortsYoungest`); use a
`SimulationBuilder` fixture (`sim().item("A",100).txn("T1").r("A").w("A",70).c()…`); mock only
boundaries (file system, clock); put `@Timeout` on engine tests; Docker must be running for `*IT`
(if Docker is unavailable on a student laptop, `./mvnw verify -DskipITs` still runs unit tests).

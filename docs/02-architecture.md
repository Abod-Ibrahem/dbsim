# 02 — Architecture (desktop, two tiers)

## 1. Overview

```
┌──────────────────────────────────────────────────────────────────────────┐
│ dbsim-app  (one JVM process on the student's computer)                    │
│                                                                           │
│  Presentation  JavaFX: FXML views + controllers (MVC), CSS                │
│       │        background work in javafx.concurrent.Task                   │
│       ▼                                                                    │
│  Services      Spring @Service, @Transactional, business rules,           │
│       │        authorization (current user), engine adapter, auditor       │
│       ▼                                                                    │
│  Data access   Spring Data JPA repositories · EntityManager ·              │
│                JdbcTemplate · classic JDBC (sandbox, catalog)              │
│                                                                           │
│  dbsim-engine  pure Java library (no Spring / JavaFX / DB)                 │
└───────────────┬───────────────────────────────────────┬──────────────────┘
                │ JDBC (user dbsim_app)                  │ JDBC (role dbsim_sandbox_admin / dbsim_sandbox)
        ┌───────▼────────┐                     ┌─────────▼───────────────────┐
        │ database dbsim │                     │ sandbox databases            │
        │ schema dbsim   │                     │ dbsim_sbx_<audit id> (temp)   │
        └────────────────┘                     └─────────────────────────────┘
                 the same local PostgreSQL 16+ server
```

Two-tier client/server: the desktop app talks to PostgreSQL directly over JDBC. There is no
application server and no REST layer.

## 2. Maven modules

| Module | Depends on | Contents |
|---|---|---|
| `dbsim-engine` | JDK only (tests: JUnit, Hamcrest) | Scheduler, concurrency-control strategies, lock manager, version store, deadlock handling, analysis (conflict graph, Adya anomalies, recoverability), validator, replay |
| `dbsim-app` | `dbsim-engine`, Spring Boot (non-web), JavaFX, PostgreSQL driver, Flyway, JasperReports, JSqlParser, Jackson YAML, spring-security-crypto | Everything else |

Parent POM: Java 21, dependency management (Spring Boot BOM, Testcontainers BOM), surefire
(unit tests `*Test`), failsafe (integration tests `*IT`), `javafx-maven-plugin` (`mainClass` =
`edu.najah.dbsim.app.Launcher`).

## 3. Packages of `dbsim-app` (package by feature, layered inside)

```
edu.najah.dbsim.app
├── Launcher.java              main(): Application.launch(DbsimFxApp.class)   (avoids JavaFX module issues in a fat jar)
├── DbsimFxApp.java            JavaFX Application: init() starts Spring, start() shows LoginView, stop() closes Spring
├── DbsimSpringConfig.java     @SpringBootApplication (non-web)
├── ui/                        ViewManager (loads FXML with Spring-aware controller factory, switches scenes),
│                              Dialogs (error / confirm / info), TaskRunner (runs Tasks on an executor, shows progress),
│                              components/ (GraphCanvas, TxnChip, SeverityBadge, StatusChip …)
├── session/                   CurrentUser (holds the logged-in AppUser id + role), AccessGuard
├── user/                      AppUserEntity, UserRepository, AuthService, UserAdminService, LoginController, RegisterController, UsersController
├── simulation/                entities (SimulationEntity, DataItemEntity, SimTransactionEntity, OperationEntity),
│                              SimulationRepository, SimulationService, SimulationValidatorAdapter (calls the engine validator),
│                              SimulationMapper (entities ⇄ engine SimulationDef), EditorController, LibraryController, SimulationListController
├── execution/                 entities (ExecutionEntity, TransactionRunEntity, …, read-only event entities),
│                              ExecutionService (start / step / run / replay), EngineStateCache,
│                              ExecutionWriter (JdbcTemplate batch inserts of events and deltas),
│                              ExecutionQueries (views), RunDialogController, PlayerController, CompareController
├── audit/                     entities (AuditEntity, UploadedFileEntity, AuditRuleEntity, FindingEntity),
│                              AuditService, AuditJob, FileStore, PurgeService, AuditListController, AuditReportController, UploadWizardController
│   ├── sandbox/               SandboxManager, SqlScriptSplitter, DumpValidator, SandboxRestorer, CatalogIntrospector (classic JDBC), SchemaModel
│   ├── workload/              WorkloadParser, AccessExtractor
│   └── rules/                 RuleCheck (Strategy), RuleRunner, S001Check …, CounterexampleBuilder
├── report/                    ReportService (JasperReports → PDF file → Desktop.open), ReportController
├── dbtools/                   DbToolsController + DbToolsService (US-E3: views, functions, trigger log)
└── dashboard/                 DashboardController, DashboardService
```

Rules: FXML controllers only talk to services; services own transactions; entities never reach the UI
(map to records). One `@Service` per feature is fine; avoid god classes.

## 4. Spring Boot + JavaFX bootstrap

```java
public class DbsimFxApp extends Application {
    private ConfigurableApplicationContext ctx;

    @Override public void init() {
        ctx = new SpringApplicationBuilder(DbsimSpringConfig.class)
                .web(WebApplicationType.NONE)
                .headless(false)
                .run(getParameters().getRaw().toArray(String[]::new));   // Flyway migrates here
    }
    @Override public void start(Stage stage) {
        ctx.getBean(ViewManager.class).init(stage).show(View.LOGIN);
    }
    @Override public void stop() { ctx.close(); Platform.exit(); }
}
// ViewManager: FXMLLoader loader = new FXMLLoader(url); loader.setControllerFactory(ctx::getBean);
// FXML controllers are Spring beans with @Scope("prototype").
```

If the database is unreachable at start-up, show a clear dialog ("Cannot connect to PostgreSQL at
localhost:5432 as dbsim_app — is the server running? See README") and exit, instead of a stack trace.

## 5. Threading

- `TaskRunner.run(String label, Callable<T> work, Consumer<T> onSuccess)` → wraps in a `Task`, binds
  a progress overlay, runs on a fixed pool (4 threads), calls `onSuccess` on the FX thread, shows
  `Dialogs.error` on failure (unwrap `DataIntegrityViolationException` → readable message, including
  the constraint/trigger name).
- Step player "Play": a `Timeline` that triggers the next step only after the previous step task finished.
- Audits run on a separate single-thread executor (one audit at a time); the audit screen polls the
  audit row every 2 s while it is QUEUED / RESTORING / ANALYZING.

## 6. Main flows

### 6.1 Step an execution
1. `PlayerController.onNext()` → `TaskRunner` → `ExecutionService.step(executionId, expectedStep)`.
2. `AccessGuard.requireExecutionOwner`.
3. Engine state from `EngineStateCache` (key executionId, holds the state at `current_step`), or rebuilt
   with `Engine.replay(def, cfg, currentStep)`.
4. `Engine.step(state)` (pure) → events + deltas.
5. **One DB transaction:** `SELECT current_step FROM execution WHERE execution_id = ? FOR UPDATE`
   (JdbcTemplate) and compare with `expectedStep`; insert events + subtype rows (batch); upsert
   `transaction_run`; insert `data_version`, `dependency_edge`, `deadlock` + members, `anomaly` +
   members; update `execution` (`current_step`, `status`, `started_at`, at the end `finished_at`,
   `is_serializable`). This is an explicit, explainable example of a transaction with row locking.
6. Update the cache; return a `StepView` record to the controller, which redraws the panels.

### 6.2 Previous step
`ExecutionService.stateAt(executionId, k)` = `Engine.replay(def, cfg, k)`; no DB writes.

### 6.3 Audit
`UploadWizardController` → `AuditService.create(files, level)` (copy files into the app data folder,
insert `audit` QUEUED + `uploaded_file` rows) → `AuditJob` on the audit executor: RESTORING
(validate, create sandbox DB, restore) → ANALYZING (introspect, run rules, insert findings) → DONE
(trigger computes health score) or FAILED. Details in `05-auditor.md`.

## 7. Configuration (`application.yml`)

```yaml
spring:
  main.web-application-type: none
  datasource:
    url: jdbc:postgresql://localhost:5432/dbsim?currentSchema=dbsim
    username: dbsim_app
    password: ${DBSIM_DB_PASSWORD:dbsim_app_pw}
  jpa:
    open-in-view: false
    hibernate.ddl-auto: validate              # Flyway owns the schema
    properties.hibernate.default_schema: dbsim
  flyway:
    schemas: dbsim
    default-schema: dbsim
dbsim:
  engine: { version: 0.1.0, max-steps: 1000, timeout-steps: 5, max-restarts: 3 }
  data-dir: ${user.home}/.dbsim              # copies of uploaded files
  audit:
    purge-after: PT24H
    sandbox:
      admin-url: jdbc:postgresql://localhost:5432/postgres
      admin-user: dbsim_sandbox_admin
      admin-password: ${DBSIM_SANDBOX_PASSWORD:dbsim_sandbox_admin_pw}
      restore-role: dbsim_sandbox
      statement-timeout: 5s
```

## 8. One-time database setup (`scripts/create-database.sql`, run as `postgres`)

```sql
CREATE ROLE dbsim_app LOGIN PASSWORD 'dbsim_app_pw';
CREATE DATABASE dbsim OWNER dbsim_app;
-- sandbox roles for the auditor (not superusers)
CREATE ROLE dbsim_sandbox NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE;
CREATE ROLE dbsim_sandbox_admin LOGIN PASSWORD 'dbsim_sandbox_admin_pw' CREATEDB NOSUPERUSER NOCREATEROLE;
GRANT dbsim_sandbox TO dbsim_sandbox_admin;
\connect dbsim
CREATE SCHEMA IF NOT EXISTS dbsim AUTHORIZATION dbsim_app;
ALTER ROLE dbsim_app SET search_path TO dbsim;
```
The README explains installing PostgreSQL + pgAdmin 4, running this script (psql or pgAdmin Query
Tool), and that the first app start creates all tables and loads the sample data through Flyway.

## 9. Design patterns used (name them in Javadoc — useful in the oral exam)

Strategy (`ConcurrencyControl`, `DeadlockPolicy`, `RuleCheck`), Observer (`EngineListener`, JavaFX
property bindings), Factory (`ConcurrencyControlFactory`), MVC (FXML views + controllers), Repository
and Service layers, Builder (test fixtures `SimulationBuilder`).

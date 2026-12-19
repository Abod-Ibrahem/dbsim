# DBSim

A desktop app that shows how a database handles several transactions at the same time.
Database course project, An-Najah National University.

## What you need

- Java 21
- PostgreSQL 16 or newer (pgAdmin comes with it)
- Git

You do not need to install Maven. The project has its own copy.

## 1. Get the project

```
git clone https://github.com/Abod-Ibrahem/dbsim.git
cd dbsim
```

## 2. Set up the database

1. In pgAdmin, create a database called `dbsim_design`.
2. Right-click it and open **Query Tool**.
3. Open and run these files from `docs/database`, in this order:
   1. `01_create_tables.sql`
   2. `02_insert_data.sql`
   3. `03_functions_triggers_views.sql`
4. To check that it worked, run `04_schema_smoke_test.sql`. The last message should be
   `ALL SCHEMA SMOKE TESTS PASSED`.

5. Run `05_create_app_user.sql`. It creates `dbsim_app`, the user the app connects as.
6. Give `dbsim_app` a password. Choose your own and run this in the Query Tool:

   ```sql
   ALTER ROLE dbsim_app PASSWORD 'your password here';
   ```

Running file 01 again erases everything in the database and starts over. It also removes the
permissions of `dbsim_app`, so **always run file 05 again after file 01**. The password stays the same.

## 3. Tell the app how to connect

1. Copy `db.properties.example` and name the copy `db.properties`.
2. Write the password of `dbsim_app` in it.

Git ignores `db.properties`, so your password stays on your computer.

## 4. Run the app

On Windows:

```
.\mvnw javafx:run
```

On Mac or Linux:

```
./mvnw javafx:run
```

The first run takes a few minutes because it downloads the libraries.

Create an account, or log in with one of the sample accounts. Their password is `Dbsim2026!`.

| Email | Role |
|---|---|
| `omar.saleh@stu.dbsim.ps` | Student |
| `rana.haddad@dbsim.ps` | Instructor |
| `admin@dbsim.ps` | Admin |

A student sees the public templates and their own simulations, runs and audits. An instructor can also
make a simulation public, and sees the runs of their own templates. The admin sees every run and audit.

### Admin panel

Sign in with an `ADMIN` account. The **Admin panel** opens automatically and is also available in the
left menu. Students and instructors cannot open it or call its administration actions.

- **Users:** view account names, emails, roles and registration dates; change roles between Student,
  Instructor and Admin. The last administrator cannot be demoted, including concurrent role changes.
  An admin who changes their own role is signed out.
- **Audit rules:** view the rule catalog and enable or disable each rule. This saves `is_enabled` in
  the database; it does not rerun audits or change existing findings. This app currently displays
  saved audits; a new-audit execution pipeline is not implemented.
- **All simulations:** open, run and delete any public or private simulation. An admin can edit a
  simulation only before it has saved runs; use Duplicate in the editor for simulations with runs.
- **Runs, Audits and Database:** view all users' saved results and export run/audit PDF reports.
  Changing an audit finding's status remains restricted to the audit owner, including for admins.

Administration actions check the current role in the database, so a demoted account's old session
cannot keep changing roles or audit rules.

## 5. Run the tests

```
.\mvnw test
```

The tests that use the database are skipped if there is no `db.properties`.
Use a separate seeded database for integration tests. To use a different connection file without
changing the app's connection, run `./mvnw.cmd test "-Ddbsim.test.config=path/to/test-db.properties"`.
Load SQL files 01, 02, 03 and 05 into that database first.

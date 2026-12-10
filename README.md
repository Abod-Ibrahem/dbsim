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

Running file 01 again erases everything in the database and starts over.

## 3. Run the app

On Windows:

```
.\mvnw javafx:run
```

On Mac or Linux:

```
./mvnw javafx:run
```

The first run takes a few minutes because it downloads the libraries.

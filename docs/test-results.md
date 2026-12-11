# Test results (issue #28)

Tested on 2026-12-11 on the `main` branch after issue #27, against the sample database.

## 1. Automated tests

`.\mvnw test` runs 277 tests: engine rules, the golden scenarios of `04-engine.md` §10, the sample runs
of the database, the services, the reports and parts of the screens. All 277 pass.

## 2. "Lost update" and "Classic deadlock" in every mode

Each run was started from the Templates screen with the run dialog and finished with **Run to end**.
The table shows what the run screen said at the end.

### Lost update (G-1): A = 100, schedule `R1(A) R2(A) W1(A,70) W2(A,50) C1 C2`

| Mode | Isolation | Deadlocks | Result | A | Serializable | Anomaly |
|---|---|---|---|---|---|---|
| Strict 2PL | Serializable | Detect | T2 aborted (deadlock victim), 1 deadlock | 70 | yes | none |
| Strict 2PL | Serializable | Wait-Die | T2 aborted (wait-die) | 70 | yes | none |
| Strict 2PL | Serializable | Wound-Wait | T2 aborted (wounded) | 70 | yes | none |
| Strict 2PL | Read Committed | Detect | both commit | 50 | no | lost update |
| Strict 2PL | Read Committed | Wait-Die | T2 aborted (wait-die) | 70 | yes | none |
| Strict 2PL | Read Committed | Wound-Wait | both commit | 50 | no | lost update |
| Strict 2PL | Read Uncommitted | Detect | both commit | 50 | no | lost update |
| Strict 2PL | Read Uncommitted | Wait-Die | T2 aborted (wait-die) | 70 | yes | none |
| Strict 2PL | Read Uncommitted | Wound-Wait | both commit | 50 | no | lost update |
| MVCC | Snapshot | Detect | T2 aborted (serialization failure) | 70 | yes | none |
| MVCC | Read Committed | Detect | both commit | 50 | no | lost update |

The four rows that G-1 lists (2PL Serializable, 2PL Read Committed, MVCC Read Committed, MVCC Snapshot)
give exactly the expected result. In the other rows, Wait-Die makes the younger T2 die when it has to
wait for T1, and Wound-Wait lets the younger T2 wait, as `04-engine.md` §5 says.

### Classic deadlock (G-6): A = 0, B = 0, schedule `W1(A,1) W2(B,2) W1(B,1) W2(A,2) C1 C2`

| Mode | Isolation | Deadlocks | Result | A, B |
|---|---|---|---|---|
| Strict 2PL | Serializable, Read Committed, Read Uncommitted | Detect | cycle T1 → T2 → T1, T2 aborted (deadlock victim), T1 commits | 1, 1 |
| Strict 2PL | Serializable, Read Committed, Read Uncommitted | Wait-Die | T1 waits, T2 dies, T1 commits | 1, 1 |
| Strict 2PL | Serializable, Read Committed, Read Uncommitted | Wound-Wait | T1 wounds T2, T1 commits after 4 steps | 1, 1 |
| MVCC | Snapshot, Read Committed | Detect | writers wait for each other, T2 aborted (deadlock victim) | 1, 1 |

Every run is serializable, has no anomaly and is strict. This is what G-6 expects.

## 3. Roles

Logged in with the sample accounts (password `Dbsim2026!`). The numbers are the rows each screen showed;
they match the rows of the database that each person may see.

| Account | Role | Templates | My simulations | Runs | Audits | "Public template" box |
|---|---|---|---|---|---|---|
| `omar.saleh@stu.dbsim.ps` | Student | 6 | 1 | 4 | 3 | hidden |
| `lina.odeh@stu.dbsim.ps` | Student | 6 | 1 | 4 | 1 | hidden |
| `rana.haddad@dbsim.ps` | Instructor | 6 | 6 | 10 | 0 | shown |
| `admin@dbsim.ps` | Admin | 6 | 0 | 12 | 6 | shown |

The instructor sees 10 runs: the runs of the instructor's own templates, also those started by students. The views
on the Database screen show each person the same rows as the Runs screen.

## 4. Bugs found

| Problem | What was done |
|---|---|
| The README did not name the admin account, so the admin role could not be tried with the README alone | Added to the README |

No bug was found that stops us from showing the app.

## 5. Still to do

- Set the app up from scratch on both laptops using only the README (section 2 of the README needs
  pgAdmin and the `postgres` password, so each of us does this on our own laptop).

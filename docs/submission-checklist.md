# DBSim course submission check

Checked on 19 December 2026 against the seven submission instructions supplied in the conversation.
This is a file and reproducibility check; it does not confirm a Moodle upload or an assessment mark.

Students:

- Qusay Al Taslaq — 12427966
- Abdalkareem Ibrahem — 12427851

## Required deliverables

| Requirement | Result | Evidence and delivery location |
|---|---|---|
| 1. Complete IDE project folder | Present | The `dbsim` folder is a standard Maven project: `pom.xml`, `src/`, `.mvn/wrapper/`, `mvnw`, and `mvnw.cmd`. Import its `pom.xml` in IntelliJ IDEA, NetBeans or Eclipse. There are 101 application Java source files, 14 FXML screens and 7 JasperReports JRXML templates. |
| 2. SQL DDL and DML file | Present and tested | `docs/database/00_complete_setup.sql` combines files 01, 02, 03 and 05. It includes schema/types/domains/tables/constraints, sample INSERTs, functions, triggers, views and app-user grants. The submission folder also exposes it as `SQL/DBSim_complete.sql`. |
| 3. Latest editable UML or EER diagram | Present | `docs/reference/ERD_UML.drawio` and `ERD_CrowsFoot.drawio`; `Referential_Integrity_Schema.drawio` is included as well. All three are copied to the submission's `Diagrams` folder. They parse as valid Draw.io XML. The UML's 13 surrogate identifier types now use Integer. All columns of all 20 SQL tables match the Crow's Foot entities, with conceptual `USER` mapped to SQL `app_user`. |
| 4. Other files needed to run | Present | `README.md`, `db.properties.example`, Maven Wrapper files, Java sources, FXML/CSS and all seven JRXML templates. `run-windows.cmd` opens the project from the correct directory. Java 21 and PostgreSQL 16+ must be installed; set the database password locally using the setup instructions. |
| 5. Omit common libraries and stay below 50 MB | Satisfied by the prepared source package | Libraries are declared in `pom.xml` and downloaded by Maven on first use. The ZIP excludes `.git`, `target`, IDE caches, the local `db.properties`, dependency JARs and temporary files. The ZIP is checked against the stricter decimal limit of 50,000,000 bytes. |
| 6. Microsoft Word report in Report only | Prepared separately using the supplied official cover | `docs/report/DBSim_Report.docx` is the current 45-page Word report, including both members' English/Arabic names, IDs, 50% contributions, 25 figures, FD coverage for all 20 tables and the normalization process. The cover's three table formats, colors and order are preserved; assessment cells remain empty. A separate copy is under `Report_Only`. `docs/report/report-requirements-checklist.md` maps all 12 report requirements to pages. |
| 7. Reduced ZIP with a text GitHub link if oversized | Size reduction is not needed; link included anyway | `GITHUB_LINK.txt` is at the root of the prepared project folder and ZIP. Repository: https://github.com/Abod-Ibrahem/dbsim |

## SQL validation performed

The combined SQL was executed on PostgreSQL 16 in a newly created scratch database, separate from
the application's database. `04_schema_smoke_test.sql` passed. The scratch database was then removed.

- 20 base tables and 34 foreign keys.
- 3 views and 11 application triggers.
- Both reporting functions and the trigger helper functions are included.
- Every table has at least five sample rows; the smallest sample tables have five.
- The source SQL files are preserved alongside the combined file.

The combined setup replaces the `dbsim` schema in whichever database is selected. Use a fresh database
named `dbsim_design`, then set the `dbsim_app` role's password and copy `db.properties.example` to
`db.properties` as described in the README. The submission contains no local database password.

## Build and application evidence

- The application code passed 289 tests with no failures, errors or skips on 18 December 2026.
- The JavaFX application was launched successfully on 19 December 2026 against the seeded database.
- The source ZIP was extracted and built successfully as a separate Maven project on 19 December 2026.
- The 45-page Word report was rendered with Microsoft Word and each rendered page was checked for layout.

## Scope and remaining checks

The required files are present. Some features of the earlier product design are outside the
implemented application: it displays saved/sample audits rather than uploading and executing a new
database audit; SCAN/INSERT/DELETE simulation operations, Basic 2PL and MVCC SSI are not implemented.
The report states these limitations explicitly. They should not be described as working features.

The supplied official cover and the 12 report requirements have now been incorporated. The BCNF
review identifies repeated execution identifiers in deadlock_member and anomaly_member, and
discusses conditional dependencies in historical/optional data. The report gives lossless BCNF
decompositions; it does not falsely claim that the current physical schema is entirely in BCNF.
Applying those migrations would also require coordinated application and integrity changes.
Earlier documents saying an item was submitted are historical notes, not verification of a
Moodle submission.

No Moodle upload is performed as part of this preparation. Submit the project ZIP in the project
section and the Word file separately in **Report only**.

package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.AuditStatus;
import edu.najah.dbsim.model.FindingStatus;
import edu.najah.dbsim.model.RuleCategory;
import edu.najah.dbsim.model.Severity;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Other audits may exist, so the tests look only at the sample audits 1 to 6. */
class AuditServiceTest extends ServiceTest {

    private static final int SAMPLE_AUDITS = 6;

    private int insert(String sql) throws Exception {
        try (Connection connection = database.connect(); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getInt(1);
        }
    }

    /** A finished audit with one ERROR, so its score is 90. */
    private int newAudit(AppUser owner) throws Exception {
        int audit = insert("INSERT INTO audit (owner_id, input_level) VALUES (" + owner.getUserId()
                + ", 1) RETURNING audit_id");
        insert("INSERT INTO finding (audit_id, rule_code, object_ref, severity, explanation) VALUES (" + audit
                + ", 'S001', 't', 'ERROR', 'x') RETURNING finding_id");
        insert("UPDATE audit SET status = 'DONE' WHERE audit_id = " + audit + " RETURNING audit_id");
        return audit;
    }

    @ParameterizedTest
    @CsvSource({"admin@dbsim.ps, 1 2 3 4 5 6", "rana.haddad@dbsim.ps, ''", "omar.saleh@stu.dbsim.ps, 1 2 6",
            "lina.odeh@stu.dbsim.ps, 3", "yousef.nasser@stu.dbsim.ps, 4", "huda.khalil@stu.dbsim.ps, 5"})
    void usersSeeOnlyTheirOwnAudits(String email, String expected) {
        List<String> ids = audits.list(sampleUser(email)).stream().map(AuditRow::id)
                .filter(id -> id <= SAMPLE_AUDITS).sorted().map(String::valueOf).toList();
        assertEquals(expected, String.join(" ", ids));
    }

    @Test
    void anotherStudentsAuditCannotBeOpened() {
        AppUser lina = sampleUser("lina.odeh@stu.dbsim.ps");
        assertThrows(UserException.class, () -> audits.get(lina, 1));
        assertThrows(UserException.class, () -> audits.findings(lina, 1));
        assertEquals(1, audits.get(sampleUser("admin@dbsim.ps"), 1).id());
    }

    @Test
    void numbersComeFromTheView() {
        AuditRow audit = audits.get(sampleUser("omar.saleh@stu.dbsim.ps"), 1);
        assertEquals("Omar Saleh", audit.owner());
        assertEquals(AuditStatus.DONE, audit.status());
        assertEquals(10, audit.findings());
        assertEquals(0, audit.critical());
        assertEquals(3, audit.errors());
        assertEquals(7, audit.warnings());
        assertEquals(0, audit.infos());
    }

    @Test
    void unfinishedAuditHasNoScore() {
        assertNull(audits.get(sampleUser("admin@dbsim.ps"), 5).score());
    }

    @Test
    void findingShowsItsRuleAndItsFix() {
        FindingRow finding = audits.findings(sampleUser("omar.saleh@stu.dbsim.ps"), 1).stream()
                .filter(f -> f.rule().equals("S001")).findFirst().orElseThrow();
        assertEquals(RuleCategory.SCHEMA, finding.category());
        assertEquals("Table without a primary key", finding.title());
        assertEquals("shop.order_items", finding.object());
        assertEquals(Severity.ERROR, finding.severity());
        assertTrue(finding.fixSql().contains("ADD PRIMARY KEY"), finding.fixSql());
    }

    @Test
    void mostSevereFindingsOfACategoryComeFirst() {
        List<FindingRow> findings = audits.findings(sampleUser("omar.saleh@stu.dbsim.ps"), 2);
        assertEquals(22, findings.size());
        for (int i = 1; i < findings.size(); i++) {
            FindingRow before = findings.get(i - 1);
            FindingRow here = findings.get(i);
            assertTrue(before.category() != here.category()
                    || before.severity().compareTo(here.severity()) >= 0, before + " before " + here);
        }
    }

    @Test
    void markingAFindingAsFixedChangesTheScore() throws Exception {
        AppUser owner = newStudent();
        int audit = newAudit(owner);
        int finding = audits.findings(owner, audit).getFirst().id();
        assertEquals(new BigDecimal("90.00"), audits.get(owner, audit).score());

        audits.setStatus(owner, finding, FindingStatus.FIXED);
        assertEquals(new BigDecimal("100.00"), audits.get(owner, audit).score());
        assertEquals(0, audits.get(owner, audit).open());
        assertEquals(FindingStatus.FIXED, audits.findings(owner, audit).getFirst().status());

        audits.setStatus(owner, finding, FindingStatus.OPEN);
        assertEquals(new BigDecimal("90.00"), audits.get(owner, audit).score());
    }

    @Test
    void onlyTheOwnerCanChangeAFinding() throws Exception {
        AppUser owner = newStudent();
        int audit = newAudit(owner);
        int finding = audits.findings(owner, audit).getFirst().id();
        for (AppUser other : List.of(newStudent(), sampleUser("admin@dbsim.ps"))) {
            assertThrows(UserException.class, () -> audits.setStatus(other, finding, FindingStatus.FIXED));
        }
        assertEquals(FindingStatus.OPEN, audits.findings(owner, audit).getFirst().status());
    }
}

package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ReportServiceTest extends ServiceTest {

    private static void assertPdf(Path file) throws Exception {
        assertEquals("%PDF", new String(Files.readAllBytes(file), 0, 4, StandardCharsets.US_ASCII));
        assertTrue(Files.size(file) > 1000);
        Files.delete(file);
    }

    @Test
    void everySampleRunHasAPdf() throws Exception {
        ReportService reports = new ReportService(database, runQueries, audits, runs);
        for (int id = 1; id <= 12; id++) {
            assertPdf(reports.runPdf(sampleUser("admin@dbsim.ps"), id));
        }
    }

    @Test
    void everySampleAuditHasAPdf() throws Exception {
        ReportService reports = new ReportService(database, runQueries, audits, runs);
        for (int id = 1; id <= 6; id++) {
            assertPdf(reports.auditPdf(sampleUser("admin@dbsim.ps"), id));
        }
    }

    @Test
    void reportsOfOtherUsersAreRefused() {
        ReportService reports = new ReportService(database, runQueries, audits, runs);
        var lina = sampleUser("lina.odeh@stu.dbsim.ps");
        assertThrows(UserException.class, () -> reports.runPdf(lina, 1));
        assertThrows(UserException.class, () -> reports.auditPdf(lina, 1));
    }
}

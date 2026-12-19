package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import edu.najah.dbsim.engine.RunSettings;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.DeadlockPolicy;
import edu.najah.dbsim.model.IsolationLevel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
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
    void arabicTextIsInThePdf() throws Exception {
        AppUser user = newStudent("سلمى");
        RunSession run = runs.start(user, 1, new RunSettings(ConcurrencyMode.STRICT_2PL, IsolationLevel.SERIALIZABLE,
                DeadlockPolicy.DETECT_YOUNGEST));
        while (!run.isFinished()) {
            run.step();
        }
        Path file = new ReportService(database, runQueries, audits, runs).runPdf(user, run.runId());
        PdfReader reader = new PdfReader(Files.readAllBytes(file));
        String text = Normalizer.normalize(new PdfTextExtractor(reader).getTextFromPage(1), Normalizer.Form.NFKC);
        reader.close();
        Files.delete(file);
        assertTrue(text.contains("سلمى") || text.contains(new StringBuilder("سلمى").reverse()), text);
    }

    @Test
    void reportsOfOtherUsersAreRefused() {
        ReportService reports = new ReportService(database, runQueries, audits, runs);
        var lina = sampleUser("lina.odeh@stu.dbsim.ps");
        assertThrows(UserException.class, () -> reports.runPdf(lina, 1));
        assertThrows(UserException.class, () -> reports.auditPdf(lina, 1));
    }
}

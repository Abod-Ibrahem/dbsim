package edu.najah.dbsim.service;

import edu.najah.dbsim.db.Database;
import edu.najah.dbsim.model.AppUser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperReport;

/** Makes the PDF reports with JasperReports. The queries are in the .jrxml files. */
public class ReportService {

    private final Database database;
    private final RunQueries runs;
    private final AuditService audits;
    private final RunService runService;
    private final Map<String, JasperReport> compiled = new HashMap<>();

    public ReportService(Database database, RunQueries runs, AuditService audits, RunService runService) {
        this.database = database;
        this.runs = runs;
        this.audits = audits;
        this.runService = runService;
    }

    public Path runPdf(AppUser user, int runId) {
        runs.details(user, runId);
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("ID", runId);
        parameters.put("RECOVERABILITY", runService.recoverability(user, runId));
        for (String part : new String[] {"transactions", "events", "deadlocks", "anomalies"}) {
            parameters.put(part.toUpperCase(), compile("run_" + part));
        }
        return pdf("run", parameters, "dbsim-run-" + runId + "-");
    }

    public Path auditPdf(AppUser user, int auditId) {
        audits.get(user, auditId);
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("ID", auditId);
        parameters.put("FINDINGS", compile("audit_findings"));
        return pdf("audit", parameters, "dbsim-audit-" + auditId + "-");
    }

    private Path pdf(String report, Map<String, Object> parameters, String fileName) {
        try (Connection connection = database.connect()) {
            Path file = Files.createTempFile(fileName, ".pdf");
            JasperExportManager.exportReportToPdfFile(
                    JasperFillManager.fillReport(compile(report), parameters, connection), file.toString());
            return file;
        } catch (JRException | IOException | SQLException e) {
            throw new UserException("The PDF could not be made: " + e.getMessage(), e);
        }
    }

    private synchronized JasperReport compile(String name) {
        JasperReport report = compiled.get(name);
        if (report == null) {
            try (InputStream source = ReportService.class.getResourceAsStream("/reports/" + name + ".jrxml")) {
                report = JasperCompileManager.compileReport(source);
            } catch (JRException | IOException e) {
                throw new UserException("The report " + name + " is broken: " + e.getMessage(), e);
            }
            compiled.put(name, report);
        }
        return report;
    }
}

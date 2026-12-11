package edu.najah.dbsim.service;

import edu.najah.dbsim.model.FindingStatus;
import edu.najah.dbsim.model.RuleCategory;
import edu.najah.dbsim.model.Severity;

/** One row of the view v_finding_detail. */
public record FindingRow(int id, String rule, RuleCategory category, String title, String object, Severity severity,
                         FindingStatus status, String explanation, String fixSql) {
}

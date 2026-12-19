package edu.najah.dbsim.service;

import edu.najah.dbsim.model.AuditStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record AuditRow(int id, int ownerId, String owner, int level, AuditStatus status, BigDecimal score,
                       OffsetDateTime createdAt, int findings, int critical, int errors, int warnings, int infos,
                       int open) {
}

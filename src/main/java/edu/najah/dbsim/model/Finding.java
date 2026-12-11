package edu.najah.dbsim.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A problem that an audit found. Only its status can change. */
@Entity
@Table(name = "finding")
public class Finding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "finding_id")
    private Integer findingId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "audit_id")
    private Audit audit;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rule_code")
    private AuditRule rule;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "simulation_id")
    private Simulation simulation;

    @Column(name = "object_ref")
    private String objectRef;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "severity")
    private Severity severity;

    @Column(name = "explanation")
    private String explanation;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "evidence")
    private String evidence;

    @Column(name = "fix_sql")
    private String fixSql;

    @Column(name = "confidence")
    private BigDecimal confidence;

    @Column(name = "confirmed_on_pg")
    private Boolean confirmedOnPg;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private FindingStatus status;


    public Integer getFindingId() {
        return findingId;
    }

    public Audit getAudit() {
        return audit;
    }

    public AuditRule getRule() {
        return rule;
    }

    public Simulation getSimulation() {
        return simulation;
    }

    public String getObjectRef() {
        return objectRef;
    }

    public Severity getSeverity() {
        return severity;
    }

    public String getExplanation() {
        return explanation;
    }

    public String getEvidence() {
        return evidence;
    }

    public String getFixSql() {
        return fixSql;
    }

    public BigDecimal getConfidence() {
        return confidence;
    }

    public Boolean getConfirmedOnPg() {
        return confirmedOnPg;
    }

    public FindingStatus getStatus() {
        return status;
    }

    public void setStatus(FindingStatus status) {
        this.status = status;
    }
}

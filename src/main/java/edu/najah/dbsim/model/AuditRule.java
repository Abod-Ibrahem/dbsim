package edu.najah.dbsim.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A rule that an audit checks, such as S001. */
@Entity
@Table(name = "audit_rule")
public class AuditRule {

    @Id
    @Column(name = "rule_code")
    private String ruleCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "category")
    private RuleCategory category;

    @Column(name = "title")
    private String title;

    @Column(name = "description")
    private String description;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "default_severity")
    private Severity defaultSeverity;

    @Column(name = "required_input_level")
    private short requiredInputLevel;

    @Column(name = "is_enabled")
    private boolean isEnabled;


    public String getRuleCode() {
        return ruleCode;
    }

    public RuleCategory getCategory() {
        return category;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public Severity getDefaultSeverity() {
        return defaultSeverity;
    }

    public short getRequiredInputLevel() {
        return requiredInputLevel;
    }

    public boolean isEnabled() {
        return isEnabled;
    }

    public void setEnabled(boolean enabled) {
        isEnabled = enabled;
    }
}

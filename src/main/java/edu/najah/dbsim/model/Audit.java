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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A check of a database design. The score is calculated by a trigger, never by this app. */
@Entity
@Table(name = "audit")
public class Audit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id")
    private Integer auditId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private AppUser owner;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "previous_audit_id")
    private Audit previousAudit;

    @Column(name = "input_level")
    private short inputLevel;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private AuditStatus status;

    @Column(name = "health_score", insertable = false, updatable = false)
    private BigDecimal healthScore;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "completed_at", insertable = false, updatable = false)
    private OffsetDateTime completedAt;

    @OneToMany(mappedBy = "audit")
    @OrderBy("findingId")
    private List<Finding> findings = new ArrayList<>();


    public Integer getAuditId() {
        return auditId;
    }

    public AppUser getOwner() {
        return owner;
    }

    public Audit getPreviousAudit() {
        return previousAudit;
    }

    public short getInputLevel() {
        return inputLevel;
    }

    public AuditStatus getStatus() {
        return status;
    }

    public BigDecimal getHealthScore() {
        return healthScore;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getCompletedAt() {
        return completedAt;
    }

    public List<Finding> getFindings() {
        return findings;
    }
}

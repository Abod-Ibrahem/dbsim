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
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One run of a simulation. Runs are written with JDBC (RunWriter), so this class only reads. */
@Entity
@Table(name = "execution")
public class Execution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "execution_id")
    private Integer executionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "simulation_id")
    private Simulation simulation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "started_by")
    private AppUser startedBy;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "concurrency_mode")
    private ConcurrencyMode concurrencyMode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "isolation_level")
    private IsolationLevel isolationLevel;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "deadlock_policy")
    private DeadlockPolicy deadlockPolicy;

    @Column(name = "restart_aborted")
    private boolean restartAborted;

    @Column(name = "engine_version")
    private String engineVersion;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private ExecutionStatus status;

    @Column(name = "current_step")
    private int currentStep;

    @Column(name = "started_at")
    private OffsetDateTime startedAt;

    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    @Column(name = "is_serializable")
    private Boolean isSerializable;

    @OneToMany(mappedBy = "execution")
    @OrderBy("id.transactionId")
    private List<TransactionRun> runs = new ArrayList<>();


    public Integer getExecutionId() {
        return executionId;
    }

    public Simulation getSimulation() {
        return simulation;
    }

    public AppUser getStartedBy() {
        return startedBy;
    }

    public ConcurrencyMode getConcurrencyMode() {
        return concurrencyMode;
    }

    public IsolationLevel getIsolationLevel() {
        return isolationLevel;
    }

    public DeadlockPolicy getDeadlockPolicy() {
        return deadlockPolicy;
    }

    public boolean isRestartAborted() {
        return restartAborted;
    }

    public String getEngineVersion() {
        return engineVersion;
    }

    public ExecutionStatus getStatus() {
        return status;
    }

    public int getCurrentStep() {
        return currentStep;
    }

    public OffsetDateTime getStartedAt() {
        return startedAt;
    }

    public OffsetDateTime getFinishedAt() {
        return finishedAt;
    }

    public Boolean getIsSerializable() {
        return isSerializable;
    }

    public List<TransactionRun> getRuns() {
        return runs;
    }
}

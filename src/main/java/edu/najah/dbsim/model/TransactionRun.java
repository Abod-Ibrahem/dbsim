package edu.najah.dbsim.model;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** What happened to one transaction in one run. */
@Entity
@Table(name = "transaction_run")
public class TransactionRun {

    @EmbeddedId
    private TransactionRunId id;

    @MapsId("executionId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execution_id")
    private Execution execution;

    @MapsId("transactionId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transaction_id")
    private SimTransaction transaction;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private TxnStatus status;

    @Column(name = "start_ts")
    private int startTs;

    @Column(name = "commit_ts")
    private Integer commitTs;

    @Column(name = "abort_reason")
    private String abortReason;

    @Column(name = "restart_count")
    private int restartCount;

    @Column(name = "next_op_seq")
    private int nextOpSeq;


    public TransactionRunId getId() {
        return id;
    }

    public Execution getExecution() {
        return execution;
    }

    public SimTransaction getTransaction() {
        return transaction;
    }

    public TxnStatus getStatus() {
        return status;
    }

    public int getStartTs() {
        return startTs;
    }

    public Integer getCommitTs() {
        return commitTs;
    }

    public String getAbortReason() {
        return abortReason;
    }

    public int getRestartCount() {
        return restartCount;
    }

    public int getNextOpSeq() {
        return nextOpSeq;
    }
}

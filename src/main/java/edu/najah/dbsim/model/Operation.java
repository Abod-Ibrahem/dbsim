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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One operation of a transaction, such as WRITE(A, 70). */
@Entity
@Table(name = "operation")
public class Operation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "operation_id")
    private Integer operationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transaction_id")
    private SimTransaction transaction;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_id")
    private DataItem item;

    @Column(name = "seq_in_txn")
    private int seqInTxn;

    @Column(name = "schedule_position")
    private int schedulePosition;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "op_type")
    private OpType opType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "write_value")
    private String writeValue;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "predicate")
    private String predicate;


    public Integer getOperationId() {
        return operationId;
    }

    public SimTransaction getTransaction() {
        return transaction;
    }

    public void setTransaction(SimTransaction transaction) {
        this.transaction = transaction;
    }

    public DataItem getItem() {
        return item;
    }

    public void setItem(DataItem item) {
        this.item = item;
    }

    public int getSeqInTxn() {
        return seqInTxn;
    }

    public void setSeqInTxn(int seqInTxn) {
        this.seqInTxn = seqInTxn;
    }

    public int getSchedulePosition() {
        return schedulePosition;
    }

    public void setSchedulePosition(int schedulePosition) {
        this.schedulePosition = schedulePosition;
    }

    public OpType getOpType() {
        return opType;
    }

    public void setOpType(OpType opType) {
        this.opType = opType;
    }

    public String getWriteValue() {
        return writeValue;
    }

    public void setWriteValue(String writeValue) {
        this.writeValue = writeValue;
    }

    public String getPredicate() {
        return predicate;
    }

    public void setPredicate(String predicate) {
        this.predicate = predicate;
    }
}

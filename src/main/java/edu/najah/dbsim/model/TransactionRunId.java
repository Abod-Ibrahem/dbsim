package edu.najah.dbsim.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;

/** The key of transaction_run, which has two columns. */
@Embeddable
public record TransactionRunId(
        @Column(name = "execution_id") Integer executionId,
        @Column(name = "transaction_id") Integer transactionId) implements Serializable {
}

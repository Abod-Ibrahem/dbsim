package edu.najah.dbsim.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
public record TransactionRunId(
        @Column(name = "execution_id") Integer executionId,
        @Column(name = "transaction_id") Integer transactionId) implements Serializable {
}

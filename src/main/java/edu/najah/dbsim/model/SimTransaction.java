package edu.najah.dbsim.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

/** One transaction of a simulation, such as T1. */
@Entity
@Table(name = "sim_transaction")
public class SimTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "transaction_id")
    private Integer transactionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "simulation_id")
    private Simulation simulation;

    @Column(name = "label")
    private String label;

    @Column(name = "description")
    private String description;

    @OneToMany(mappedBy = "transaction", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("seqInTxn")
    private List<Operation> operations = new ArrayList<>();


    public Integer getTransactionId() {
        return transactionId;
    }

    public Simulation getSimulation() {
        return simulation;
    }

    public void setSimulation(Simulation simulation) {
        this.simulation = simulation;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<Operation> getOperations() {
        return operations;
    }

    public Operation addOperation(OpType type, DataItem item, String value, int position) {
        Operation operation = new Operation();
        operation.setTransaction(this);
        operation.setSeqInTxn(operations.size() + 1);
        operation.setSchedulePosition(position);
        operation.setOpType(type);
        operation.setItem(item);
        operation.setWriteValue(value);
        operations.add(operation);
        return operation;
    }
}

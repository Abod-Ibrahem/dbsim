package edu.najah.dbsim.model;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.db.TestDatabase;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Loads runs and audits. Other rows may exist, so it finds the sample rows by id. */
class RunAndAuditDataTest {

    private Jpa jpa;
    private EntityManager em;

    @BeforeEach
    void open() {
        jpa = new Jpa(TestDatabase.config());
        em = jpa.createEntityManager();
    }

    @AfterEach
    void close() {
        if (em != null) em.close();
        if (jpa != null) jpa.close();
    }

    @ParameterizedTest
    @CsvSource({
            "1, Lost update, STRICT_2PL, SERIALIZABLE, COMPLETED, true",
            "2, Lost update, MVCC_SI, READ_COMMITTED, COMPLETED, false",
            "3, Lost update, MVCC_SI, SNAPSHOT, COMPLETED, true",
            "4, Dirty read, STRICT_2PL, READ_UNCOMMITTED, COMPLETED, true",
            "5, Write skew: doctors on call, MVCC_SI, SNAPSHOT, COMPLETED, false",
            "6, Classic deadlock, STRICT_2PL, SERIALIZABLE, COMPLETED, true",
            "7, Phantom read, STRICT_2PL, REPEATABLE_READ, COMPLETED, false",
            "8, Non-repeatable read, MVCC_SI, READ_COMMITTED, COMPLETED, false",
            "9, Three-way deadlock, STRICT_2PL, SERIALIZABLE, PAUSED,",
            "10, Write skew: doctors on call, STRICT_2PL, SERIALIZABLE, COMPLETED, true",
            "11, Classic deadlock, MVCC_SI, SNAPSHOT, COMPLETED, true",
            "12, Replay: lost update in transfer, MVCC_SI, READ_COMMITTED, CREATED,"})
    void sampleRunsLoad(int id, String simulation, ConcurrencyMode mode, IsolationLevel isolation,
            ExecutionStatus status, Boolean serializable) {
        Execution run = em.find(Execution.class, id);
        assertEquals(simulation, run.getSimulation().getName());
        assertEquals(mode, run.getConcurrencyMode());
        assertEquals(isolation, run.getIsolationLevel());
        assertEquals(status, run.getStatus());
        assertEquals(serializable, run.getIsSerializable());
    }

    @Test
    void allTransactionsOfTheSampleRunsLoad() {
        int transactions = 0;
        for (int id = 1; id <= 12; id++) {
            transactions += em.find(Execution.class, id).getRuns().size();
        }
        assertEquals(23, transactions);
    }

    @Test
    void transactionRunIsFoundByItsTwoColumnKey() {
        TransactionRun victim = em.find(TransactionRun.class, new TransactionRunId(6, 12));
        assertEquals("T2", victim.getTransaction().getLabel());
        assertEquals("Classic deadlock", victim.getExecution().getSimulation().getName());
        assertEquals(TxnStatus.ABORTED, victim.getStatus());
        assertEquals("deadlock victim", victim.getAbortReason());
        assertNull(victim.getCommitTs());
        assertNull(em.find(TransactionRun.class, new TransactionRunId(6, 1)));
    }

    @ParameterizedTest
    @CsvSource({
            "1, omar.saleh@stu.dbsim.ps, DONE, 10",
            "2, omar.saleh@stu.dbsim.ps, DONE, 22",
            "3, lina.odeh@stu.dbsim.ps, FAILED, 0",
            "4, yousef.nasser@stu.dbsim.ps, ANALYZING, 0",
            "5, huda.khalil@stu.dbsim.ps, QUEUED, 0",
            "6, omar.saleh@stu.dbsim.ps, DONE, 7"})
    void sampleAuditsLoad(int id, String owner, AuditStatus status, int findings) {
        Audit audit = em.find(Audit.class, id);
        assertEquals(owner, audit.getOwner().getEmail());
        assertEquals(status, audit.getStatus());
        assertEquals(findings, audit.getFindings().size());
    }

    @Test
    void auditFindingAndRuleAreConnected() {
        Audit second = em.find(Audit.class, 2);
        assertEquals(1, second.getPreviousAudit().getAuditId());

        Finding first = em.find(Audit.class, 1).getFindings().getFirst();
        assertEquals("shop.order_items", first.getObjectRef());
        assertEquals(Severity.ERROR, first.getSeverity());
        assertTrue(first.getEvidence().contains("S001"), first.getEvidence());
        assertEquals("Table without a primary key", first.getRule().getTitle());
        assertEquals(RuleCategory.SCHEMA, first.getRule().getCategory());

        Finding lostUpdate = second.getFindings().stream()
                .filter(finding -> finding.getRule().getRuleCode().equals("C001")).findFirst().orElseThrow();
        assertEquals(8, lostUpdate.getSimulation().getSimulationId());
    }

    @Test
    void sampleRulesLoad() {
        assertEquals(31, em.createQuery("select count(r) from AuditRule r", Long.class).getSingleResult());
    }

    /** Rolls back at the end, so it leaves nothing in the database. */
    @Test
    void changingAFindingUpdatesTheScore() {
        em.getTransaction().begin();
        Audit audit = em.find(Audit.class, 1);
        Finding error = audit.getFindings().getFirst();
        error.setStatus(FindingStatus.OPEN);
        em.flush();
        em.refresh(audit);
        BigDecimal before = audit.getHealthScore();

        error.setStatus(FindingStatus.FIXED);
        em.flush();
        em.refresh(audit);
        assertEquals(0, before.add(BigDecimal.TEN).compareTo(audit.getHealthScore()),
                before + " -> " + audit.getHealthScore());
        em.getTransaction().rollback();
    }
}

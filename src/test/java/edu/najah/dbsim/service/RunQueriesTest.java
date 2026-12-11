package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.ConcurrencyMode;
import edu.najah.dbsim.model.EventType;
import edu.najah.dbsim.model.ExecutionStatus;
import edu.najah.dbsim.model.IsolationLevel;
import edu.najah.dbsim.model.TxnStatus;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Other runs may exist, so the tests look only at the sample runs 1 to 12. */
class RunQueriesTest extends ServiceTest {

    private static final int SAMPLE_RUNS = 12;

    private List<Integer> sampleRunsOf(String email) {
        return runQueries.list(sampleUser(email)).stream().map(RunRow::id).filter(id -> id <= SAMPLE_RUNS)
                .sorted().toList();
    }

    @Test
    void newestRunsComeFirst() {
        List<Integer> ids = runQueries.list(sampleUser("admin@dbsim.ps")).stream().map(RunRow::id).toList();
        assertEquals(ids.stream().sorted(Comparator.reverseOrder()).toList(), ids);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "admin@dbsim.ps | 1 2 3 4 5 6 7 8 9 10 11 12",
            "rana.haddad@dbsim.ps | 1 2 3 4 5 6 7 8 10 11",
            "omar.saleh@stu.dbsim.ps | 1 2 3 12",
            "lina.odeh@stu.dbsim.ps | 4 5 9 10",
            "yousef.nasser@stu.dbsim.ps | 6 7 11",
            "huda.khalil@stu.dbsim.ps | 8"})
    void usersSeeRunsTheyStartedAndRunsOfTheirSimulations(String email, String expected) {
        String ids = String.join(" ", sampleRunsOf(email).stream().map(String::valueOf).toList());
        assertEquals(expected, ids);
    }

    @ParameterizedTest
    @CsvSource({"omar.saleh@stu.dbsim.ps, 4", "lina.odeh@stu.dbsim.ps, 1", "rana.haddad@dbsim.ps, 12"})
    void otherRunsCannotBeOpened(String email, int run) {
        AppUser user = sampleUser(email);
        UserException e = assertThrows(UserException.class, () -> runQueries.details(user, run));
        assertTrue(e.getMessage().contains("may not open"), e.getMessage());
    }

    @Test
    void newStudentSeesNoRuns() {
        assertEquals(List.of(), runQueries.list(newStudent()));
    }

    @Test
    void numbersComeFromTheView() {
        RunRow run = runQueries.details(sampleUser("admin@dbsim.ps"), 6).run();
        assertEquals("Classic deadlock", run.simulation());
        assertEquals("Yousef Nasser", run.startedBy());
        assertEquals(ConcurrencyMode.STRICT_2PL, run.mode());
        assertEquals(IsolationLevel.SERIALIZABLE, run.isolation());
        assertEquals(ExecutionStatus.COMPLETED, run.status());
        assertEquals(6, run.steps());
        assertEquals(2, run.transactions());
        assertEquals(1, run.commits());
        assertEquals(1, run.aborts());
        assertEquals(2, run.waits());
        assertEquals(1, run.deadlocks());
        assertEquals(0, run.anomalies());
        assertEquals("Yes", run.serializableText());
    }

    @ParameterizedTest
    @CsvSource({"1, 2, 1, 0", "2, 2, 0, 1", "3, 2, 0, 0", "4, 2, 0, 1", "5, 2, 0, 1", "6, 2, 1, 0", "7, 2, 0, 1",
            "8, 2, 0, 1", "9, 3, 1, 0", "10, 2, 1, 0", "11, 2, 1, 0", "12, 0, 0, 0"})
    void everySampleRunCanBeOpened(int run, int transactions, int deadlocks, int anomalies) {
        RunDetails details = runQueries.details(sampleUser("admin@dbsim.ps"), run);
        assertEquals(transactions, details.transactions().size());
        assertEquals(deadlocks, details.deadlocks().size());
        assertEquals(anomalies, details.anomalies().size());
    }

    @Test
    void deadlockRunShowsTransactionsEventsAndTheCycle() {
        RunDetails details = runQueries.details(sampleUser("admin@dbsim.ps"), 6);
        assertEquals(new RunDetails.Txn("T2", TxnStatus.ABORTED, 2, null, "deadlock victim"),
                details.transactions().get(1));
        assertEquals(6, details.transactions().getFirst().commitTs());
        assertEquals(16, details.events().size());
        assertEquals(1, details.events().getFirst().step());
        assertTrue(details.events().stream().anyMatch(e -> e.type() == EventType.DEADLOCK_DETECTED));
        assertEquals(new RunDetails.Deadlock(4, "T1 -> T2", "T2"), details.deadlocks().getFirst());
    }

    @Test
    void anomalyShowsItsTransactions() {
        RunDetails.AnomalyRow anomaly = runQueries.details(sampleUser("admin@dbsim.ps"), 2).anomalies().getFirst();
        assertEquals("G_SINGLE", anomaly.phenomenon());
        assertTrue(anomaly.members().contains("T1") && anomaly.members().contains("T2"), anomaly.members());
    }

    @Test
    void unfinishedRunHasNoVerdict() {
        RunRow run = runQueries.details(sampleUser("admin@dbsim.ps"), 12).run();
        assertEquals(ExecutionStatus.CREATED, run.status());
        assertNull(run.startedAt());
        assertEquals("-", run.serializableText());
    }
}

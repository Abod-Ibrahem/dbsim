package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class DatabaseToolsTest extends ServiceTest {

    @Test
    void viewsFunctionsAndTriggerWork() {
        DatabaseTools tools = new DatabaseTools(database);
        var admin = sampleUser("admin@dbsim.ps");
        for (DatabaseTools.View view : DatabaseTools.View.values()) {
            TableData data = tools.show(admin, view);
            assertTrue(data.columns().size() > 5);
            assertFalse(data.rows().isEmpty());
        }
        assertEquals("49.00", tools.call(admin, DatabaseTools.Function.HEALTH_SCORE, 1));
        assertEquals("0.167", tools.call(admin, DatabaseTools.Function.THROUGHPUT, 6));
        assertTrue(tools.tryToChangeAnEvent(admin, 6).contains("append-only"));
    }

    @Test
    void studentSeesOnlyOwnRowsInTheViews() {
        DatabaseTools tools = new DatabaseTools(database);
        var lina = sampleUser("lina.odeh@stu.dbsim.ps");
        assertEquals(1, tools.show(lina, DatabaseTools.View.AUDIT_REPORT).rows().size());
        assertThrows(UserException.class, () -> tools.call(lina, DatabaseTools.Function.HEALTH_SCORE, 1));
        assertThrows(UserException.class, () -> tools.tryToChangeAnEvent(lina, 1));
    }
}

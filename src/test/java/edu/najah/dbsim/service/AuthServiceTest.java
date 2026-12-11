package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.UserRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AuthServiceTest extends ServiceTest {

    @Test
    void demoAccountCanLogIn() {
        assertEquals("Omar Saleh", sampleUser(" Omar.Saleh@stu.dbsim.ps ").getFullName());
    }

    @Test
    void wrongEmailAndWrongPasswordGiveTheSameMessage() {
        String wrongPassword = assertThrows(UserException.class,
                () -> auth.login("omar.saleh@stu.dbsim.ps", "nope")).getMessage();
        String wrongEmail = assertThrows(UserException.class,
                () -> auth.login("nobody@dbsim.ps", "nope")).getMessage();
        assertEquals(wrongPassword, wrongEmail);
    }

    @Test
    void newAccountIsAStudentWithALowerCaseEmailAndCanLogIn() {
        AppUser user = newStudent();
        assertEquals(UserRole.STUDENT, user.getRole());
        assertEquals(user.getEmail().toLowerCase(), user.getEmail());
        assertEquals(user.getUserId(), auth.login(user.getEmail(), "password1").getUserId());
    }

    @Test
    void emailCanBeUsedOnlyOnce() {
        UserException e = assertThrows(UserException.class,
                () -> auth.register("Other", "OMAR.saleh@stu.dbsim.ps", "password1"));
        assertTrue(e.getMessage().contains("already"), e.getMessage());
    }

    @ParameterizedTest
    @CsvSource({"'', a@b.co, password1", "Name, not-an-email, password1", "Name, a@b.co, short1",
            "Name, a@b.co, onlyletters", "Name, a@b.co, 12345678"})
    void badInputIsRejected(String name, String email, String password) {
        assertThrows(UserException.class, () -> auth.register(name, email, password));
    }

    @Test
    void passwordLongerThanBcryptAllowsIsRejected() {
        assertThrows(UserException.class, () -> auth.register("Name", "a@b.co", "a1".repeat(40)));
    }
}

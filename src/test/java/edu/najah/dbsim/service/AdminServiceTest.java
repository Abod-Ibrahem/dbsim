package edu.najah.dbsim.service;

import static org.junit.jupiter.api.Assertions.*;

import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.UserRole;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AdminServiceTest extends ServiceTest {

    private AdminService admin() {
        return new AdminService(jpa);
    }

    private AppUser administrator() {
        return sampleUser("admin@dbsim.ps");
    }

    @Test
    void panelIncludesOtherUsersPrivateSimulationsAndTheRuleCatalog() {
        AppUser student = newStudent();
        int simulation = simulations.copy(student, 1);
        AdminService.Panel panel = admin().load(administrator());
        assertTrue(panel.users().stream().anyMatch(u -> u.id() == student.getUserId()));
        assertTrue(panel.rules().stream().anyMatch(r -> r.code().equals("S001")));
        assertTrue(panel.simulations().stream().anyMatch(s -> s.id() == simulation && !s.isPublic()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"omar.saleh@stu.dbsim.ps", "rana.haddad@dbsim.ps"})
    void studentsAndInstructorsCannotReadThePanelOrChangeSettings(String email) {
        AppUser actor = sampleUser(email);
        AppUser target = newStudent();
        AdminService.RuleRow rule = admin().load(administrator()).rules().getFirst();
        assertThrows(UserException.class, () -> admin().load(actor));
        assertThrows(UserException.class, () -> admin().changeRole(actor, target.getUserId(), UserRole.ADMIN));
        assertThrows(UserException.class, () -> admin().setRuleEnabled(actor, rule.code(), !rule.enabled()));
        assertEquals(UserRole.STUDENT, auth.login(target.getEmail(), "password1").getRole());
        assertEquals(rule, admin().load(administrator()).rules().stream()
                .filter(r -> r.code().equals(rule.code())).findFirst().orElseThrow());
    }

    @Test
    void changingTheRoleInMemoryDoesNotGrantAdministratorAccess() {
        AppUser actor = newStudent();
        actor.setRole(UserRole.ADMIN);
        assertThrows(UserException.class, () -> admin().load(actor));
        assertThrows(UserException.class, () -> admin().changeRole(actor, actor.getUserId(), UserRole.ADMIN));
        assertThrows(UserException.class, () -> admin().setRuleEnabled(actor, "S001", false));
    }

    @Test
    void administratorCanAssignEveryRoleAndChangesSurviveANewLogin() {
        AppUser actor = administrator();
        AppUser target = newStudent();
        for (UserRole role : List.of(UserRole.INSTRUCTOR, UserRole.ADMIN, UserRole.STUDENT)) {
            admin().changeRole(actor, target.getUserId(), role);
            assertEquals(role, auth.login(target.getEmail(), "password1").getRole());
        }
    }

    @Test
    void theLastAdministratorCannotBeDemoted() {
        AppUser actor = administrator();
        assertEquals(1, admin().load(actor).users().stream().filter(u -> u.role() == UserRole.ADMIN).count(),
                "This test needs the sample database with one administrator.");
        for (UserRole role : List.of(UserRole.STUDENT, UserRole.INSTRUCTOR)) {
            UserException error = assertThrows(UserException.class,
                    () -> admin().changeRole(actor, actor.getUserId(), role));
            assertTrue(error.getMessage().contains("last administrator"));
            assertEquals(UserRole.ADMIN, administrator().getRole());
        }
    }

    @Test
    void anAdministratorMayDemoteThemselvesWhenAnotherAdministratorRemains() {
        AppUser actor = administrator();
        AppUser target = newStudent();
        admin().changeRole(actor, target.getUserId(), UserRole.ADMIN);
        AppUser promoted = auth.login(target.getEmail(), "password1");
        admin().changeRole(promoted, promoted.getUserId(), UserRole.STUDENT);
        assertEquals(UserRole.STUDENT, auth.login(target.getEmail(), "password1").getRole());
        assertEquals(UserRole.ADMIN, administrator().getRole());
    }

    @Test
    void aDemotedAdministratorsOldSessionCannotContinueUsingThePanel() {
        AppUser actor = administrator();
        AppUser target = newStudent();
        admin().changeRole(actor, target.getUserId(), UserRole.ADMIN);
        AppUser oldSession = auth.login(target.getEmail(), "password1");
        admin().changeRole(actor, target.getUserId(), UserRole.INSTRUCTOR);
        assertEquals(UserRole.ADMIN, oldSession.getRole());
        assertThrows(UserException.class, () -> admin().load(oldSession));
        assertThrows(UserException.class, () -> admin().changeRole(oldSession, target.getUserId(), UserRole.ADMIN));
        assertThrows(UserException.class, () -> admin().setRuleEnabled(oldSession, "S001", false));
    }

    @Test
    void auditRuleCanBeDisabledAndEnabledWithoutChangingExistingFindings() {
        AppUser actor = administrator();
        AdminService.RuleRow rule = admin().load(actor).rules().getFirst();
        var before = audits.findings(actor, 1);
        try {
            admin().setRuleEnabled(actor, rule.code(), false);
            assertFalse(admin().load(actor).rules().stream().filter(r -> r.code().equals(rule.code()))
                    .findFirst().orElseThrow().enabled());
            admin().setRuleEnabled(actor, rule.code(), true);
            assertTrue(admin().load(actor).rules().stream().filter(r -> r.code().equals(rule.code()))
                    .findFirst().orElseThrow().enabled());
            assertEquals(before, audits.findings(actor, 1));
        } finally {
            admin().setRuleEnabled(actor, rule.code(), rule.enabled());
        }
    }

    @Test
    void missingUsersRolesAndRulesGiveAReadableError() {
        AppUser actor = administrator();
        assertThrows(UserException.class, () -> admin().changeRole(actor, Integer.MAX_VALUE, UserRole.STUDENT));
        assertThrows(UserException.class, () -> admin().changeRole(actor, actor.getUserId(), null));
        assertThrows(UserException.class, () -> admin().setRuleEnabled(actor, "UNKNOWN", true));
        assertThrows(UserException.class, () -> admin().setRuleEnabled(actor, null, true));
        assertThrows(UserException.class, () -> admin().load(null));
    }
}

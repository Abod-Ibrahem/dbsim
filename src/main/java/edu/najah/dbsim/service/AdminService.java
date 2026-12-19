package edu.najah.dbsim.service;

import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.AuditRule;
import edu.najah.dbsim.model.RuleCategory;
import edu.najah.dbsim.model.Severity;
import edu.najah.dbsim.model.UserRole;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;

/** Administrator-only actions. Authorisation always uses the current database role. */
public class AdminService {

    /** Safe to display: contains no password hash. */
    public record UserRow(int id, String name, String email, UserRole role, OffsetDateTime createdAt) { }

    public record RuleRow(String code, String title, String description, RuleCategory category,
                          Severity severity, short level, boolean enabled) { }

    public record Panel(List<UserRow> users, List<RuleRow> rules, List<SimulationRow> simulations) { }

    private final Jpa jpa;

    public AdminService(Jpa jpa) {
        this.jpa = jpa;
    }

    public Panel load(AppUser actor) {
        try (EntityManager em = jpa.createEntityManager()) {
            requireAdmin(em, actor);
            List<UserRow> users = em.createQuery("SELECT u FROM AppUser u ORDER BY u.fullName, u.userId", AppUser.class)
                    .getResultList().stream()
                    .map(u -> new UserRow(u.getUserId(), u.getFullName(), u.getEmail(), u.getRole(), u.getCreatedAt()))
                    .toList();
            List<RuleRow> rules = em.createQuery("SELECT r FROM AuditRule r ORDER BY r.ruleCode", AuditRule.class)
                    .getResultList().stream()
                    .map(r -> new RuleRow(r.getRuleCode(), r.getTitle(), r.getDescription(), r.getCategory(),
                            r.getDefaultSeverity(), r.getRequiredInputLevel(), r.isEnabled()))
                    .toList();
            List<SimulationRow> simulations = em.createQuery(SimulationService.list("true"), SimulationRow.class)
                    .getResultList();
            return new Panel(users, rules, simulations);
        }
    }

    public void changeRole(AppUser actor, int userId, UserRole role) {
        jpa.inTransaction(em -> {
            // Serialize role writes so concurrent demotions cannot remove the last two admins.
            em.createNativeQuery("LOCK TABLE dbsim.app_user IN SHARE ROW EXCLUSIVE MODE").executeUpdate();
            requireAdmin(em, actor);
            if (role == null) {
                throw new UserException("Choose a role.");
            }
            AppUser target = em.find(AppUser.class, userId);
            if (target == null) {
                throw new UserException("This user no longer exists. Refresh the admin panel.");
            }
            if (target.getRole() == UserRole.ADMIN && role != UserRole.ADMIN
                    && em.createQuery("SELECT count(u) FROM AppUser u WHERE u.role = :role", Long.class)
                            .setParameter("role", UserRole.ADMIN).getSingleResult() <= 1) {
                throw new UserException("The last administrator cannot be demoted. Promote another user first.");
            }
            target.setRole(role);
            return null;
        });
    }

    /** Saves the catalog setting; existing audits and findings are left intact. */
    public void setRuleEnabled(AppUser actor, String code, boolean enabled) {
        jpa.inTransaction(em -> {
            requireAdmin(em, actor);
            AuditRule rule = code == null ? null : em.find(AuditRule.class, code);
            if (rule == null) {
                throw new UserException("This audit rule no longer exists. Refresh the admin panel.");
            }
            rule.setEnabled(enabled);
            return null;
        });
    }

    private static void requireAdmin(EntityManager em, AppUser actor) {
        AppUser current = actor == null || actor.getUserId() == null
                ? null : em.find(AppUser.class, actor.getUserId());
        if (current == null || current.getRole() != UserRole.ADMIN) {
            throw new UserException("Only administrators may use the admin panel. Sign in again if your role changed.");
        }
    }
}

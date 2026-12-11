package edu.najah.dbsim.service;

import at.favre.lib.crypto.bcrypt.BCrypt;
import edu.najah.dbsim.db.Jpa;
import edu.najah.dbsim.model.AppUser;
import edu.najah.dbsim.model.UserRole;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/** Login and registration. */
public class AuthService {

    private static final int BCRYPT_COST = 10;
    /** BCrypt ignores everything after 72 bytes. */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final Jpa jpa;

    public AuthService(Jpa jpa) {
        this.jpa = jpa;
    }

    public AppUser login(String email, String password) {
        try (EntityManager em = jpa.createEntityManager()) {
            List<AppUser> found = em.createQuery("SELECT u FROM AppUser u WHERE u.email = :email", AppUser.class)
                    .setParameter("email", normalize(email)).getResultList();
            if (found.isEmpty() || !matches(password, found.getFirst().getPasswordHash())) {
                throw new UserException("The email or the password is wrong.");
            }
            return found.getFirst();
        }
    }

    public AppUser register(String name, String email, String password) {
        checkName(name);
        checkEmail(email);
        checkPassword(password);
        AppUser user = new AppUser();
        user.setFullName(name.trim());
        user.setEmail(normalize(email));
        user.setRole(UserRole.STUDENT);
        user.setPasswordHash(BCrypt.with(BCrypt.Version.VERSION_2B).hashToString(BCRYPT_COST, password.toCharArray()));
        return jpa.inTransaction(em -> {
            em.persist(user);
            return user;
        });
    }

    private static boolean matches(String password, String hash) {
        return password.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES
                && BCrypt.verifyer().verify(password.toCharArray(), hash).verified;
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static void checkName(String name) {
        if (name.isBlank() || name.trim().length() > 120) {
            throw new UserException("Write your name, with at most 120 characters.");
        }
    }

    private static void checkEmail(String email) {
        if (!normalize(email).matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || email.trim().length() > 254) {
            throw new UserException("Write a correct email address.");
        }
    }

    private static void checkPassword(String password) {
        if (password.length() < 8 || !password.matches("(?s).*\\p{L}.*") || !password.matches("(?s).*\\d.*")) {
            throw new UserException("The password needs at least 8 characters, with a letter and a digit.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new UserException("The password is too long.");
        }
    }
}

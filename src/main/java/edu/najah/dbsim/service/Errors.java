package edu.najah.dbsim.service;

import edu.najah.dbsim.db.DatabaseException;
import java.sql.SQLException;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

/** Turns exceptions into messages for the user. */
public final class Errors {

    private Errors() {
    }

    /** Wraps any exception in a UserException, so that the screens can show its message. */
    public static UserException wrap(Throwable error) {
        return error instanceof UserException e ? e : new UserException(message(error), error);
    }

    public static String message(Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause()) {
            if (e instanceof UserException || e instanceof DatabaseException) {
                return e.getMessage();
            }
            if (e instanceof PSQLException postgres) {
                return message(postgres);
            }
            if (e instanceof SQLException) {
                return "The database reported a problem:\n" + e.getMessage();
            }
        }
        return "Something went wrong: " + error.getMessage();
    }

    private static String message(PSQLException error) {
        ServerErrorMessage server = error.getServerErrorMessage();
        if (server == null) {
            return "The connection to PostgreSQL was lost. Check that it is running.";
        }
        String constraint = server.getConstraint() == null ? "" : server.getConstraint();
        return switch (constraint) {
            case "uq_app_user_email" -> "There is already an account with this email.";
            case "email_address_check" -> "This is not a correct email address.";
            case "uq_simulation_owner_name" -> "You already have a simulation with this name.";
            default -> switch (String.valueOf(error.getSQLState())) {
                case "22P02" -> "A value is not correct JSON. Write a number, a text, true, false, or {\"name\": value}.";
                case "22001" -> "A text is too long.";
                default -> "The database rejected this:\n" + server.getMessage();
            };
        };
    }
}

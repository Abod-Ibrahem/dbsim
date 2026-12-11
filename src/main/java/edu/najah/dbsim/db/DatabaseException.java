package edu.najah.dbsim.db;

/** A database problem with a message that can be shown to the user as it is. */
public class DatabaseException extends RuntimeException {

    public DatabaseException(String message) {
        super(message);
    }

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }
}

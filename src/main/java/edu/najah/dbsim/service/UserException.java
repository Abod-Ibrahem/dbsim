package edu.najah.dbsim.service;

/** Something went wrong, with a message that can be shown to the user as it is. */
public class UserException extends RuntimeException {

    public UserException(String message) {
        super(message);
    }

    public UserException(String message, Throwable cause) {
        super(message, cause);
    }
}

package edu.najah.dbsim.engine;

public enum Recoverability {
    STRICT("strict"),
    CASCADELESS("cascadeless"),
    RECOVERABLE("recoverable"),
    NON_RECOVERABLE("non-recoverable");

    private final String text;

    Recoverability(String text) {
        this.text = text;
    }

    @Override
    public String toString() {
        return text;
    }
}

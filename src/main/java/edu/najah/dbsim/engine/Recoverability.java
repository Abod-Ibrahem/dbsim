package edu.najah.dbsim.engine;

/** How safe a schedule is when a transaction aborts, from the safest to the least safe. */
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

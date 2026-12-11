package edu.najah.dbsim.ui;

/** How things are written on the screens. */
final class Format {

    private Format() {
    }

    /** READ_COMMITTED becomes "Read Committed". */
    static String name(Enum<?> label) {
        StringBuilder words = new StringBuilder();
        for (String word : label.name().split("_")) {
            words.append(words.isEmpty() ? "" : " ").append(word.charAt(0))
                    .append(word.substring(1).toLowerCase());
        }
        return words.toString();
    }
}

package edu.najah.dbsim.ui;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** How things are written on the screens. */
final class Format {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private Format() {
    }

    static String date(OffsetDateTime date) {
        return date == null ? "" : date.atZoneSameInstant(ZoneId.systemDefault()).format(DATE);
    }

    static String text(Object value) {
        return value == null ? "" : value.toString();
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

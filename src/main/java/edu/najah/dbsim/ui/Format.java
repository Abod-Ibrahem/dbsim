package edu.najah.dbsim.ui;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** How things are written on the screens. */
final class Format {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final List<String> TXN_COLORS = List.of("#1f5fa8", "#b4530a", "#2b7a3d", "#7b3fa0", "#a01f4b",
            "#0f7680", "#6b5b00", "#4a4f5c");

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
        return switch (label.name()) {
            case "STRICT_2PL" -> "Strict 2PL";
            case "BASIC_2PL" -> "Basic 2PL";
            case "MVCC_SI" -> "MVCC";
            case "MVCC_SSI" -> "MVCC (SSI)";
            case "DETECT_YOUNGEST" -> "Detect, abort the youngest";
            case "WAIT_DIE" -> "Wait-Die";
            case "WOUND_WAIT" -> "Wound-Wait";
            default -> {
                StringBuilder words = new StringBuilder();
                for (String word : label.name().split("_")) {
                    words.append(words.isEmpty() ? "" : " ").append(word.charAt(0))
                            .append(word.substring(1).toLowerCase());
                }
                yield words.toString();
            }
        };
    }

    /** Every transaction has its own colour on all screens. */
    static String txnColor(int index) {
        return TXN_COLORS.get(index % TXN_COLORS.size());
    }
}

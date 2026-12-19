package edu.najah.dbsim.engine;

import java.math.BigInteger;
import java.util.Comparator;

public final class NaturalOrder {

    public static final Comparator<String> LABELS = Comparator
            .comparing(NaturalOrder::text)
            .thenComparing(NaturalOrder::number)
            .thenComparing(Comparator.naturalOrder());

    private NaturalOrder() {
    }

    private static String text(String label) {
        return label.replaceAll("\\d+$", "");
    }

    private static BigInteger number(String label) {
        String digits = label.substring(text(label).length());
        return digits.isEmpty() ? BigInteger.ZERO : new BigInteger(digits);
    }
}

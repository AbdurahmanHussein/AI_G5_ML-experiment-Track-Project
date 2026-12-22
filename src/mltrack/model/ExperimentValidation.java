package mltrack.model;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Shared validation rules for entered and imported experiment data. */
public final class ExperimentValidation {
    private ExperimentValidation() {}

    public static String date(String value) {
        try {
            return LocalDate.parse(value).toString();
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("Enter a valid date in YYYY-MM-DD format.", error);
        }
    }

    public static int positiveSize(int value, String label) {
        if (value < 1) throw new IllegalArgumentException(label + " must be positive.");
        return value;
    }

    public static double finiteNumber(String value) {
        try {
            double number = Double.parseDouble(value);
            if (Double.isFinite(number)) return number;
        } catch (NumberFormatException ignored) {
            // Invalid and non-finite input use the same validation message.
        }
        throw new IllegalArgumentException("Enter a finite number (e.g. 0.92).");
    }
}

package net.ofatech.controlcore.domain.model.material;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * One known value of a material: a number, or a range when the source gives one. An unknown value is an empty
 * {@link Optional} and never a number, so 0 is refused.
 *
 * @param low the number, or the low end of the range, in the unit of its {@link ValueKind}
 * @param high the same number, or the high end of the range
 * @param basis how the source got it
 * @param source where it comes from
 * @param conditions when it holds, for example {@code 20 °C}; empty if the source does not say
 * @param original the number and unit as the source wrote them, if ControlCore or a mod corrected them
 * @since API 2.9.0
 */
public record MaterialValue(
        double low, double high, Basis basis, String source, String conditions, Optional<String> original) {

    /** How a value was found. */
    public enum Basis {
        /** Measured. */
        MEASURED,
        /** Calculated, not measured. */
        PREDICTED,
        /** The source does not say. */
        UNSTATED,
        /** Set by an admin of this server. */
        SERVER
    }

    /** Checks the values. */
    public MaterialValue {
        if (!valid(low) || !valid(high) || low > high) {
            throw new DomainException("a material's value must be a number above 0, not " + low + " to " + high);
        }
        Guard.notNull(basis, "basis");
        Guard.notNull(source, "source");
        Guard.notNull(conditions, "conditions");
        Guard.notNull(original, "original");
    }

    /**
     * Whether a number can be a value.
     *
     * @param number the number
     * @return true if it is finite and above 0
     */
    public static boolean valid(double number) {
        return Double.isFinite(number) && number > 0;
    }

    /**
     * Makes a value of one number.
     *
     * @param number the number
     * @param source where it comes from
     * @return the value, with {@link Basis#UNSTATED}
     * @throws DomainException if the number is not above 0
     */
    public static MaterialValue of(double number, String source) {
        return range(number, number, source);
    }

    /**
     * Makes a value that lies between two numbers.
     *
     * @param low the low end
     * @param high the high end
     * @param source where it comes from
     * @return the value, with {@link Basis#UNSTATED}
     * @throws DomainException if a number is not above 0, or the low end is the higher one
     */
    public static MaterialValue range(double low, double high, String source) {
        return new MaterialValue(low, high, Basis.UNSTATED, source, "", Optional.empty());
    }

    /**
     * The same value, found in another way.
     *
     * @param changed how the source got it
     * @return the new value
     */
    public MaterialValue withBasis(Basis changed) {
        return new MaterialValue(low, high, changed, source, conditions, original);
    }

    /**
     * The same value under some conditions.
     *
     * @param changed when it holds
     * @return the new value
     */
    public MaterialValue withConditions(String changed) {
        return new MaterialValue(low, high, basis, source, changed, original);
    }

    /**
     * The same value, marked as a correction of what the source says.
     *
     * @param written the number and unit as the source wrote them
     * @return the new value
     */
    public MaterialValue correctedFrom(String written) {
        return new MaterialValue(low, high, basis, source, conditions, Optional.of(written));
    }
}

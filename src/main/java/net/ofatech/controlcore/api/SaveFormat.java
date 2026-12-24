package net.ofatech.controlcore.api;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;

/**
 * The current version of one saved thing and the steps that bring older versions up to it.
 *
 * <pre>{@code
 * SaveFormat format = SaveFormat.version(2)
 *         .upgrade(0, old -> old)
 *         .upgrade(1, GroupUpgrades::addJoinTimes);
 * }</pre>
 *
 * <p>Version 0 is a save made before it had a version number. Its step gets the old text exactly as it was, which may
 * not be JSON. Every step must return JSON. Formats never change; {@link #upgrade} returns a new one.
 */
public final class SaveFormat {

    private final int current;
    private final Map<Integer, UnaryOperator<String>> steps;

    private SaveFormat(int current, Map<Integer, UnaryOperator<String>> steps) {
        this.current = current;
        this.steps = steps;
    }

    /**
     * Starts a format.
     *
     * @param current the version the mod writes today, 1 or higher
     * @return a format without upgrade steps
     * @throws DomainException if {@code current} is below 1
     */
    public static SaveFormat version(int current) {
        if (current < 1) {
            throw new DomainException("a save version must be 1 or higher, not " + current);
        }
        return new SaveFormat(current, Map.of());
    }

    /**
     * Adds the step that turns version {@code from} into {@code from + 1}.
     *
     * @param from the version the step reads, from 0 up to one below the current version
     * @param step gets the old text and returns the new JSON; it must not change anything else, because it may run
     *     again after a failure
     * @return a new format with the step
     * @throws DomainException if {@code from} is out of range or already has a step
     */
    public SaveFormat upgrade(int from, UnaryOperator<String> step) {
        Guard.notNull(step, "step");
        if (from < 0 || from >= current) {
            throw new DomainException(
                    "no upgrade from version " + from + " is possible: the current version is " + current);
        }
        if (steps.containsKey(from)) {
            throw new DomainException("version " + from + " already has an upgrade step");
        }
        Map<Integer, UnaryOperator<String>> more = new HashMap<>(steps);
        more.put(from, step);
        return new SaveFormat(current, Map.copyOf(more));
    }

    /**
     * The version the mod writes today.
     *
     * @return 1 or higher
     */
    public int current() {
        return current;
    }

    /**
     * The step that reads a version.
     *
     * @param from the version the step reads
     * @return the step, or empty if there is none
     */
    public Optional<UnaryOperator<String>> step(int from) {
        return Optional.ofNullable(steps.get(from));
    }

    /**
     * Checks that no step is missing from version 1 up. ControlCore does this when the format is first used; call it in
     * a unit test to find a gap earlier. The step from version 0 is optional.
     *
     * @throws DomainException if a step is missing
     */
    public void check() {
        for (int from = 1; from < current; from++) {
            if (!steps.containsKey(from)) {
                throw new DomainException("the upgrade step from version " + from + " is missing");
            }
        }
    }
}

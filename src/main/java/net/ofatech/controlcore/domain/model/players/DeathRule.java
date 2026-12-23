package net.ofatech.controlcore.domain.model.players;

import java.util.Locale;
import java.util.Optional;

public record DeathRule(Choice choice, int items, int wear) {

    public enum Choice {
        DEFAULT,
        KEEP,
        DROP,
        CUSTOM;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final DeathRule DEFAULT = new DeathRule(Choice.DEFAULT, 0, 0);
    public static final DeathRule KEEP = new DeathRule(Choice.KEEP, 0, 0);
    public static final DeathRule DROP = new DeathRule(Choice.DROP, 0, 0);
    /** What the game itself takes on death. */
    public static final DeathRule CUSTOM_START = new DeathRule(Choice.CUSTOM, 50, 10);

    public DeathRule {
        if (items < 0 || items > 100 || wear < 0 || wear > 100) {
            throw new IllegalArgumentException("Percentages go from 0 to 100: " + items + ", " + wear);
        }
    }

    public static DeathRule custom(int items, int wear) {
        return new DeathRule(Choice.CUSTOM, items, wear);
    }

    public String encode() {
        return choice == Choice.CUSTOM ? choice.id() + ":" + items + ":" + wear : choice.id();
    }

    public static Optional<DeathRule> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        for (DeathRule plain : new DeathRule[] {DEFAULT, KEEP, DROP}) {
            if (plain.encode().equals(text)) {
                return Optional.of(plain);
            }
        }
        String[] parts = text.split(":", -1);
        if (parts.length != 3 || !Choice.CUSTOM.id().equals(parts[0])) {
            return Optional.empty();
        }
        try {
            return Optional.of(custom(Integer.parseInt(parts[1]), Integer.parseInt(parts[2])));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}

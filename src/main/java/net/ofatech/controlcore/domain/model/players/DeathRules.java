package net.ofatech.controlcore.domain.model.players;

public final class DeathRules {

    public enum Source {
        PLAYER,
        WORLD,
        SERVER,
        GAME
    }

    public record Outcome(Source source, DeathRule rule) {}

    private DeathRules() {}

    public static Outcome resolve(DeathRule player, DeathRule world, DeathRule server, boolean gameKeepsItems) {
        if (!player.equals(DeathRule.DEFAULT)) {
            return new Outcome(Source.PLAYER, player);
        }
        if (!world.equals(DeathRule.DEFAULT)) {
            return new Outcome(Source.WORLD, world);
        }
        if (!server.equals(DeathRule.DEFAULT) && !gameKeepsItems) {
            return new Outcome(Source.SERVER, server);
        }
        return new Outcome(Source.GAME, DeathRule.DEFAULT);
    }
}

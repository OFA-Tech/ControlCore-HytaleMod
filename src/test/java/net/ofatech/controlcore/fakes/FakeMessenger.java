package net.ofatech.controlcore.fakes;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.Messenger;

public final class FakeMessenger implements Messenger {

    public boolean failsBroadcast;

    public record Sent(PlayerId to, String text) {}

    public final List<Sent> sent = new CopyOnWriteArrayList<>();
    public final List<String> broadcasts = new CopyOnWriteArrayList<>();
    public final List<String> titles = new CopyOnWriteArrayList<>();

    public volatile boolean broken;
    public Runnable onBroadcast = () -> {};

    @Override
    public void send(PlayerId player, String text) {
        if (broken) {
            throw new IllegalStateException("Cannot send");
        }
        sent.add(new Sent(player, text));
    }

    @Override
    public void broadcast(String text) {
        if (failsBroadcast) {
            throw new IllegalStateException("cannot send");
        }
        onBroadcast.run();
        broadcasts.add(text);
    }

    @Override
    public void title(PlayerId player, String title, String subtitle) {
        titles.add((player == null ? "all" : player.toString()) + ": " + title + " | " + subtitle);
    }

    @Override
    public void titleAll(String title, String subtitle) {
        titles.add("all: " + title + " | " + subtitle);
    }

    public List<String> textsTo(PlayerId player) {
        return sent.stream().filter(s -> s.to().equals(player)).map(Sent::text).toList();
    }
}

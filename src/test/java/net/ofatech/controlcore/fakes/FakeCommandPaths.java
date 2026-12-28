package net.ofatech.controlcore.fakes;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.ports.game.CommandPaths;

/** A small command tree, resolved as Hytale does: the first word, then subcommands while the next word names one. */
public final class FakeCommandPaths implements CommandPaths {

    public static final class Node {
        private final String name;
        private final Map<String, Node> subs = new HashMap<>();

        private Node(String name) {
            this.name = name;
        }

        public Node sub(String name, String... aliases) {
            Node node = new Node(name);
            subs.put(name, node);
            for (String alias : aliases) {
                subs.put(alias, node);
            }
            return node;
        }
    }

    private final Map<String, Node> commands = new HashMap<>();
    public volatile RuntimeException failing;

    public Node command(String name, String... aliases) {
        Node node = new Node(name);
        commands.put(name, node);
        for (String alias : aliases) {
            commands.put(alias, node);
        }
        return node;
    }

    public void remove(String name) {
        commands.remove(name);
    }

    @Override
    public Optional<String> resolve(String command) {
        if (failing != null) {
            throw failing;
        }
        List<String> words = List.of(command.split(" ", -1));
        Node node = commands.get(words.getFirst().toLowerCase(Locale.ROOT));
        if (node == null) {
            return Optional.empty();
        }
        StringBuilder path = new StringBuilder(node.name);
        for (String word : words.subList(1, words.size())) {
            Node next = node.subs.get(word.toLowerCase(Locale.ROOT));
            if (next == null) {
                break;
            }
            node = next;
            path.append(' ').append(node.name);
        }
        return Optional.of(path.toString());
    }
}

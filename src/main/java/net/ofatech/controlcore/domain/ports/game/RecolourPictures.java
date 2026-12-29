package net.ofatech.controlcore.domain.ports.game;

import java.util.List;

/** Paints recoloured pictures and hands them to the game. */
public interface RecolourPictures {

    /** One picture to make; {@code mask} is null for one colour, {@code colours} are the mask's parts in order. */
    record Job(String target, String source, String mask, List<Integer> colours, String modId) {}

    /** A job that cannot be done is logged and skipped. */
    void paint(List<Job> jobs);
}

package net.ofatech.controlcore.api;

import java.util.List;

/**
 * Every answer to one question.
 *
 * @param values the answers, highest priority first
 * @param failedLinks ids of the links that offered this service but failed on this question or are off after failing. A
 *     question about safety must treat one of these as a no
 * @param <R> what an answer is
 * @since API 2.7.0
 */
public record Answers<R>(List<R> values, List<String> failedLinks) {

    public Answers {
        values = List.copyOf(values);
        failedLinks = List.copyOf(failedLinks);
    }
}

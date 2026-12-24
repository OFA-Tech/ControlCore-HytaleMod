package net.ofatech.controlcore.api;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * Optional extras between mods, and the services they offer. A missing, old or failing mod only switches the link off. Get it
 * from {@link ControlCoreApi#links()}.
 *
 * @since API 2.7.0
 */
public interface LinksApi {

    /**
     * The same API with one player's rights: only admins see the list.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     */
    LinksApi actingFor(PlayerId player);

    /**
     * Adds a link. It starts when the server has started, or at once if it already has. The same id again replaces the link.
     *
     * @param link the link
     * @return closing it stops and removes the link
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the mod has another kind of setting under the id of the
     *     link's switch
     */
    Subscription register(Link link);

    /**
     * Every link and how it is doing.
     *
     * @return the links, sorted by id; empty if this API may not see them
     */
    List<LinkStatus> list();

    /**
     * Asks the providers of a service one by one until one answers: the higher priority first, then the mod id that comes first
     * in the alphabet. One that fails or answers {@code null} is passed over.
     *
     * @param service the service's interface
     * @param question asks one provider; keep other work out of it, because a failure counts against the provider's link
     * @param <S> the service type
     * @param <R> what an answer is
     * @return the first answer; empty if nobody answered, so have a default of your own
     */
    <S, R> Optional<R> askFirst(Class<S> service, Function<? super S, ? extends R> question);

    /**
     * Asks every provider of a service, in the same order. A {@code null} answer is left out.
     *
     * @param service the service's interface
     * @param question asks one provider; keep other work out of it, because a failure counts against the provider's link
     * @param <S> the service type
     * @param <R> what an answer is
     * @return the answers, and the links that failed
     */
    <S, R> Answers<R> askAll(Class<S> service, Function<? super S, ? extends R> question);
}

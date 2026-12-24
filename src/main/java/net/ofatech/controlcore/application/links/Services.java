package net.ofatech.controlcore.application.links;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What the running links offer, in the order they are asked. */
final class Services {

    record Offer(RunningLink link, RunningLink.Part part, String modId, int priority, Object provider) {}

    private static final Comparator<Offer> ORDER = Comparator.comparingInt(Offer::priority)
            .reversed()
            .thenComparing(Offer::modId)
            .thenComparing(offer -> offer.link().id());

    private final Map<Class<?>, List<Offer>> offers = new ConcurrentHashMap<>();

    void add(Class<?> service, Offer offer) {
        offers.merge(service, List.of(offer), (old, added) -> {
            List<Offer> all = new ArrayList<>(old);
            all.addAll(added);
            all.sort(ORDER);
            return List.copyOf(all);
        });
    }

    void remove(Class<?> service, Offer offer) {
        offers.computeIfPresent(service, (key, old) -> {
            List<Offer> left = old.stream().filter(one -> one != offer).toList();
            return left.isEmpty() ? null : left;
        });
    }

    List<Offer> of(Class<?> service) {
        return offers.getOrDefault(service, List.of());
    }
}

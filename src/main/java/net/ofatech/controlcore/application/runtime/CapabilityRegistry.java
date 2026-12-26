package net.ofatech.controlcore.application.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.ports.platform.Capabilities;

/** One winner per capability whatever the order the mods bind in: the lowest mod id, listed as a clash. */
final class CapabilityRegistry implements Capabilities {

    private volatile AddonTable<Object> offers;
    private final List<Subscription> held = new ArrayList<>();

    void decideIn(AddonTable<Object> table) {
        this.offers = table;
    }

    @Override
    public <T> Optional<T> find(Class<T> capability) {
        AddonTable<Object> table = offers;
        return table == null
                ? Optional.empty()
                : table.find(capability.getName()).map(capability::cast);
    }

    synchronized void offer(String modId, Class<?> capability, Object implementation) {
        held.add(offers.put(modId, capability.getName(), 0, implementation));
    }

    synchronized void clear() {
        held.forEach(Subscription::close);
        held.clear();
    }
}

package net.ofatech.controlcore.api;

import java.util.List;
import java.util.function.Consumer;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * One optional extra a mod has when other mods are there, for example "suits raise HelixCore traits". Admins get a
 * switch for it: the server setting {@code modId:link-key}, on by default.
 *
 * @param id {@code modId:key}, for example {@code technicalcore:suit-traits}; kept in lower case
 * @param name its name for admins
 * @param description what it does, for admins
 * @param needs the mods it needs; may be empty
 * @param start sets the link up. It runs only when every needed mod is there in a fitting version, so keep all code that
 *     names another mod's classes in a class of its own that only this touches
 * @since API 2.7.0
 */
public record Link(String id, Text name, Text description, List<Needs> needs, Consumer<LinkContext> start) {

    /**
     * Creates a link.
     *
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the id is not {@code modId:key} or something is null
     */
    public Link {
        id = SettingId.of(id).toString();
        Guard.notNull(name, "name");
        Guard.notNull(description, "description");
        needs = List.copyOf(Guard.notNull(needs, "needs"));
        Guard.notNull(start, "start");
    }

    /**
     * A mod the link needs.
     *
     * @param modId the mod as in its manifest, {@code Group:Name}, for example {@code OFATech:HelixCore}
     * @param versions the versions that fit, written as in a manifest, for example {@code >=0.2.0}; empty or {@code *} for
     *     any
     */
    public record Needs(String modId, String versions) {

        /**
         * Creates a need.
         *
         * @throws net.ofatech.controlcore.domain.guard.DomainException if the mod id is blank
         */
        public Needs {
            modId = Guard.notBlank(modId, "modId").strip();
            versions = versions == null ? "" : versions.strip();
        }
    }
}

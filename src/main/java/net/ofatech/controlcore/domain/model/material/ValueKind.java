package net.ofatech.controlcore.domain.model.material;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * A kind of value a material can have, such as its density. Every value of a kind is in the kind's unit.
 *
 * @param id the kind's id, {@code modId:key}, for example {@code controlcore:density}; kept in lower case
 * @param name its name for players
 * @param unit the unit as shown after a number, for example {@code g/cm³}; may be empty
 * @since API 2.9.0
 */
public record ValueKind(String id, Text name, String unit) {

    /** Checks the values. */
    public ValueKind {
        id = SettingId.of(id).toString();
        Guard.notNull(name, "name");
        Guard.notNull(unit, "unit");
    }
}

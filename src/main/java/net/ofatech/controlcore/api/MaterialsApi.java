package net.ofatech.controlcore.api;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.MaterialForm;
import net.ofatech.controlcore.domain.model.material.MaterialValue;
import net.ofatech.controlcore.domain.model.material.ValueKind;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The materials all mods share, with their values. Get it from {@link ControlCoreApi#materials()}.
 *
 * <p>A value comes from the first of these that has one: what an admin set on this server, what a mod changed with
 * {@link #changeValue}, the material's own entry. If none has it, the value is unknown: an empty {@link Optional},
 * never 0. Say what your mod does then.
 *
 * <p>When two mods add the same id, the higher priority wins, then the mod id that comes first in the alphabet, and
 * admins see the clash on the Health tab. ControlCore's own entries have priority 0. Ids are {@code modId:name}; upper
 * and lower case are the same. Every change of a material, an item or a liquid publishes
 * {@link net.ofatech.controlcore.domain.event.MaterialChanged}.
 *
 * @since API 2.9.0
 */
public interface MaterialsApi {

    /**
     * The same API with one player's rights: everyone may look, only admins may set or reset, and History names the
     * player. Without it a mod acts with full rights and History says that a mod did it.
     *
     * <p>It does not limit {@link #add}, {@link #addKind}, {@link #changeValue}, {@link #addItem} and {@link #addLiquid}.
     * Those are the mod's own entries, as in the other tables, and must never be called because a player asked.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     */
    MaterialsApi actingFor(PlayerId player);

    /**
     * Adds a material. The same mod adding the same id again replaces it.
     *
     * <p>This is the mod's own entry: {@link #actingFor} does not limit it. Never call it because a player asked; use
     * {@link #setValue} for that.
     *
     * @param modId the mod that adds it
     * @param priority the higher one wins; use 0 unless it is meant to replace another mod's
     * @param material the material
     * @return close it to take the material out again
     */
    Subscription add(String modId, int priority, Material material);

    /**
     * Adds a kind of value.
     *
     * <p>This is the mod's own entry: {@link #actingFor} does not limit it. Never call it because a player asked; use
     * {@link #setValue} for that.
     *
     * @param modId the mod that adds it
     * @param priority the higher one wins
     * @param kind the kind
     * @return close it to take the kind out again
     */
    Subscription addKind(String modId, int priority, ValueKind kind);

    /**
     * Changes a value of a material, also one that another mod adds later. An admin's own number still wins.
     *
     * <p>This is the mod's own entry: {@link #actingFor} does not limit it. Never call it because a player asked; use
     * {@link #setValue} for that.
     *
     * @param modId the mod that changes it
     * @param priority the higher one wins if several mods change the same value
     * @param materialId the material
     * @param kindId the kind of value
     * @param value the value
     * @return close it to give the old value back
     * @throws net.ofatech.controlcore.domain.guard.DomainException if an id is not {@code modId:name}
     */
    Subscription changeValue(String modId, int priority, String materialId, String kindId, MaterialValue value);

    /**
     * Every material, with the values that count now.
     *
     * @return the materials, sorted by id
     */
    List<Material> all();

    /**
     * One material, with the values that count now.
     *
     * @param materialId the material
     * @return the material, or empty if it is not on the list
     */
    Optional<Material> find(String materialId);

    /**
     * Every kind of value.
     *
     * @return the kinds, sorted by id
     */
    List<ValueKind> kinds();

    /**
     * One value.
     *
     * @param materialId the material
     * @param kindId the kind of value, for example {@code controlcore:density}
     * @return the value, or empty if it is unknown or the material is not on the list
     */
    Optional<MaterialValue> value(String materialId, String kindId);

    /**
     * Sets a value for this server, as an admin does. It is kept if the material's mod is taken out.
     *
     * @param materialId the material
     * @param kindId the kind of value
     * @param number the number, above 0, in the kind's unit
     * @return success, or an error such as {@code Materials.Forbidden}, {@code Materials.Unknown},
     *     {@code Materials.UnknownKind} or {@code Materials.BadNumber}
     */
    Result<Void> setValue(String materialId, String kindId, double number);

    /**
     * Takes this server's own value back. Does nothing if there is none.
     *
     * @param materialId the material
     * @param kindId the kind of value
     * @return success, or an error such as {@code Materials.Forbidden}
     */
    Result<Void> resetValue(String materialId, String kindId);

    /**
     * Says that an item is a material in one form. Call it in your mod's {@code setup()}: Hytale's items are marked for
     * recipes when the server has started. A link made later gets no tag, and a link closed later leaves its tag on the
     * item, until the next start or until Hytale loads that item's file again. If two mods link one item to different
     * materials, the rule for tables decides.
     *
     * <p>This is the mod's own entry: {@link #actingFor} does not limit it. Never call it because a player asked.
     *
     * @param modId the mod that links it
     * @param priority the higher one wins; use 0 unless it is meant to replace another mod's link
     * @param itemId the item's id in Hytale
     * @param materialId the material
     * @param form the form: {@code ore}, {@code bar} or one of your own, such as {@code dust}
     * @return close it to take the link out again
     * @throws net.ofatech.controlcore.domain.guard.DomainException if an id or the form cannot be used
     */
    Subscription addItem(String modId, int priority, String itemId, String materialId, String form);

    /**
     * Says that a liquid of Hytale is a material.
     *
     * <p>This is the mod's own entry: {@link #actingFor} does not limit it. Never call it because a player asked.
     *
     * @param modId the mod that links it
     * @param priority the higher one wins
     * @param liquidId the id of Hytale's fluid, for example {@code Water_Source}; each variant needs its own link
     * @param materialId the material
     * @return close it to take the link out again
     * @throws net.ofatech.controlcore.domain.guard.DomainException if an id cannot be used
     */
    Subscription addLiquid(String modId, int priority, String liquidId, String materialId);

    /**
     * What an item is made of.
     *
     * @param itemId the item's id in Hytale
     * @return the material and form, or empty if the item is not linked
     */
    Optional<MaterialForm> ofItem(String itemId);

    /**
     * What a liquid is.
     *
     * @param liquidId the id of Hytale's fluid
     * @return the material's id, or empty if the liquid is not linked
     */
    Optional<String> ofLiquid(String liquidId);

    /**
     * Every item that is this material in this form.
     *
     * @param materialId the material
     * @param form the form
     * @return the item ids: Hytale's own first, then by the id of the mod that linked them
     */
    List<String> items(String materialId, String form);

    /**
     * The item a machine should make: the one an admin chose, or else the first of {@link #items}.
     *
     * @param materialId the material
     * @param form the form
     * @return the item's id, or empty if no item is linked
     */
    Optional<String> preferredItem(String materialId, String form);

    /**
     * Chooses the item machines make on this server, as an admin does. While that item is not linked, the default counts.
     *
     * @param materialId the material
     * @param form the form
     * @param itemId one of {@link #items}
     * @return success, or an error such as {@code Materials.Forbidden} or {@code Materials.NotThatItem}
     */
    Result<Void> setPreferredItem(String materialId, String form, String itemId);

    /**
     * Takes this server's choice back. Does nothing if there is none.
     *
     * @param materialId the material
     * @param form the form
     * @return success, or an error such as {@code Materials.Forbidden}
     */
    Result<Void> resetPreferredItem(String materialId, String form);
}
